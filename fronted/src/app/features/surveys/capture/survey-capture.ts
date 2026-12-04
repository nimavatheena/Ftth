import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, input, OnInit, signal, viewChild } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MAT_SNACK_BAR_DEFAULT_OPTIONS, MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { errorMessage } from '../../../core/api/problem';
import { GeolocationService, GpsFix } from '../../../core/geo/geolocation.service';
import { PointGeometry } from '../../../core/geo/geojson';
import { downscaleImage } from '../../../shared/image';
import { AuthImage } from '../../../shared/ui/auth-image';
import { ConfirmData, ConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { SurveyStatusChip } from '../../../shared/ui/survey-status-chip';
import { SurveyMap } from '../survey-map/survey-map';
import {
  BUILDING_TYPES,
  DUCT_AVAILABILITY,
  OBSTRUCTIONS,
  optionLabel,
  Photo,
  PointAttributes,
  POLE_CONDITIONS,
  Survey,
  SurveyPoint,
} from '../survey.models';
import { SurveysService } from '../surveys.service';
import { PendingPoint, PointOutbox } from './point-outbox';

/** Above this the fix is flagged as imprecise (typical phone GPS outdoors: 3–10 m). */
export const ACCURACY_WARN_M = 25;

interface Draft {
  pointId: string;
  isNew: boolean;
  geometry: PointGeometry;
  accuracy: number | null;
  capturedAt: string;
  photos: Photo[];
}

@Component({
  selector: 'app-survey-capture',
  imports: [
    DecimalPipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatFormFieldModule,
    MatInputModule,
    MatIconModule,
    MatProgressBarModule,
    SurveyMap,
    SurveyStatusChip,
    AuthImage,
  ],
  templateUrl: './survey-capture.html',
  // On a phone the bottom of the screen holds the main actions; notifications go to the top
  // so they never cover (and swallow taps on) "Save point" or "Submit for review".
  providers: [MatSnackBar, { provide: MAT_SNACK_BAR_DEFAULT_OPTIONS, useValue: { verticalPosition: 'top' } }],
  styleUrl: './survey-capture.scss',
})
export class SurveyCapture implements OnInit {
  private readonly api = inject(SurveysService);
  private readonly outbox = inject(PointOutbox);
  private readonly snack = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  protected readonly gps = inject(GeolocationService);

  readonly id = input.required<string>();

  private readonly map = viewChild(SurveyMap);

  protected readonly survey = signal<Survey | null>(null);
  protected readonly serverPoints = signal<SurveyPoint[]>([]);
  protected readonly draft = signal<Draft | null>(null);
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly uploading = signal(0);
  protected readonly error = signal<string | null>(null);
  protected readonly syncError = signal<string | null>(null);
  protected readonly online = signal(typeof navigator === 'undefined' ? true : navigator.onLine);
  protected readonly placeMode = signal(false);

  protected readonly poleConditions = POLE_CONDITIONS;
  protected readonly ductOptions = DUCT_AVAILABILITY;
  protected readonly obstructions = OBSTRUCTIONS;
  protected readonly buildingTypes = BUILDING_TYPES;
  protected readonly warnAccuracy = ACCURACY_WARN_M;

  protected readonly form = inject(NonNullableFormBuilder).group({
    poleCondition: [null as string | null],
    ductAvailability: [null as string | null],
    obstruction: [null as string | null],
    buildingType: [null as string | null],
    homesCount: [null as number | null, [Validators.min(0), Validators.max(100000)]],
    remarks: ['', Validators.maxLength(4000)],
  });

  protected readonly fix = computed<GpsFix | null>(() => {
    const s = this.gps.state();
    return s.kind === 'fix' ? s.fix : null;
  });

  protected readonly pending = computed(() => this.outbox.items().filter((p) => p.surveyId === this.id()));
  protected readonly pendingIds = computed(() => new Set(this.pending().map((p) => p.pointId)));

  /** Server points plus not-yet-synced local ones (local wins). */
  protected readonly points = computed<SurveyPoint[]>(() => {
    const local = this.pending().map((p) => this.toPoint(p));
    const localIds = new Set(local.map((p) => p.id));
    return [...this.serverPoints().filter((p) => !localIds.has(p.id)), ...local];
  });

  protected readonly canSubmit = computed(
    () => (this.survey()?.permissions.actions.includes('SUBMIT') ?? false) && this.pending().length === 0,
  );

  constructor() {
    const destroyRef = inject(DestroyRef);
    const goOnline = () => {
      this.online.set(true);
      void this.sync();
    };
    const goOffline = () => this.online.set(false);
    window.addEventListener('online', goOnline);
    window.addEventListener('offline', goOffline);
    destroyRef.onDestroy(() => {
      window.removeEventListener('online', goOnline);
      window.removeEventListener('offline', goOffline);
      this.gps.stop();
    });
  }

  ngOnInit(): void {
    this.gps.start();
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    Promise.all([firstValueFrom(this.api.get(this.id())), firstValueFrom(this.api.points(this.id()))])
      .then(([survey, pts]) => {
        this.survey.set(survey);
        this.serverPoints.set(pts.features);
        this.error.set(null);
        void this.sync();
      })
      .catch((err) => this.error.set(errorMessage(err, 'This survey could not be loaded.')))
      .finally(() => this.loading.set(false));
  }

  // ---------------------------------------------------------------- capture

  protected captureHere(): void {
    const f = this.fix();
    if (!f) return;
    this.startDraft([f.lon, f.lat], f.accuracy);
  }

  protected placeOnMap(lonLat: [number, number]): void {
    this.placeMode.set(false);
    const d = this.draft();
    if (d) {
      // Moving the point being edited.
      this.draft.set({ ...d, geometry: { type: 'Point', coordinates: lonLat }, accuracy: null });
      return;
    }
    this.startDraft(lonLat, null);
  }

  private startDraft(lonLat: [number, number], accuracy: number | null): void {
    this.form.reset({ poleCondition: null, ductAvailability: null, obstruction: null, buildingType: null, homesCount: null, remarks: '' });
    this.draft.set({
      pointId: crypto.randomUUID(),
      isNew: true,
      geometry: { type: 'Point', coordinates: [round(lonLat[0]), round(lonLat[1])] },
      accuracy: accuracy === null ? null : Math.round(accuracy * 10) / 10,
      capturedAt: new Date().toISOString(),
      photos: [],
    });
  }

  protected edit(p: SurveyPoint): void {
    if (this.draft()?.isNew) return;
    const a = p.properties;
    this.form.reset({
      poleCondition: a.poleCondition,
      ductAvailability: a.ductAvailability,
      obstruction: a.obstruction,
      buildingType: a.buildingType,
      homesCount: a.homesCount,
      remarks: a.remarks ?? '',
    });
    this.draft.set({
      pointId: p.id,
      isNew: false,
      geometry: p.geometry,
      accuracy: a.gpsAccuracyM,
      capturedAt: a.capturedAt,
      photos: a.photos ?? [],
    });
  }

  protected selectFromMap(id: string): void {
    const p = this.points().find((x) => x.id === id);
    if (p) this.edit(p);
  }

  protected cancel(): void {
    this.draft.set(null);
    this.placeMode.set(false);
  }

  protected stepHomes(delta: number): void {
    const c = this.form.controls.homesCount;
    c.setValue(Math.max(0, (c.value ?? 0) + delta));
    c.markAsDirty();
  }

  /** Saves the draft. Offline (or on a network error) it goes to the device outbox instead. */
  protected async save(): Promise<boolean> {
    const d = this.draft();
    if (!d) return false;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return false;
    }
    const v = this.form.getRawValue();
    const properties: PointAttributes = {
      gpsAccuracyM: d.accuracy,
      capturedAt: d.capturedAt,
      poleCondition: v.poleCondition,
      ductAvailability: v.ductAvailability,
      obstruction: v.obstruction,
      buildingType: v.buildingType,
      homesCount: v.homesCount,
      remarks: v.remarks.trim() || null,
    };
    const queued: PendingPoint = { surveyId: this.id(), pointId: d.pointId, geometry: d.geometry, properties, queuedAt: Date.now() };

    if (!this.online()) {
      this.outbox.put(queued);
      this.snack.open('Saved on this device. It will be sent when you are back online.', undefined, { duration: 3500 });
      this.draft.set(null);
      return true;
    }
    this.saving.set(true);
    try {
      const saved = await firstValueFrom(this.api.savePoint(this.id(), d.pointId, d.geometry, properties));
      this.upsertServerPoint(saved);
      this.outbox.remove(d.pointId);
      this.refreshSurvey();
      this.draft.set({ ...d, isNew: false, photos: saved.properties.photos });
      return true;
    } catch (err) {
      if (err instanceof HttpErrorResponse && err.status === 0) {
        this.outbox.put(queued);
        this.online.set(false);
        this.snack.open('No connection. Saved on this device; it will be sent later.', undefined, { duration: 3500 });
        this.draft.set(null);
        return true;
      }
      this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
      return false;
    } finally {
      this.saving.set(false);
    }
  }

  protected async saveAndClose(): Promise<void> {
    if (await this.save()) {
      if (this.draft()) this.snack.open('Point saved', undefined, { duration: 2000 });
      this.draft.set(null);
    }
  }

  protected remove(): void {
    const d = this.draft();
    if (!d) return;
    if (d.isNew) {
      this.cancel();
      return;
    }
    const data: ConfirmData = { title: 'Delete this point?', message: 'Its photos are deleted too.', confirmLabel: 'Delete', destructive: true };
    this.dialog
      .open(ConfirmDialog, { data })
      .afterClosed()
      .subscribe(async (ok) => {
        if (!ok) return;
        if (this.pendingIds().has(d.pointId)) {
          this.outbox.remove(d.pointId);
          if (!this.serverPoints().some((p) => p.id === d.pointId)) {
            this.draft.set(null);
            return;
          }
        }
        try {
          await firstValueFrom(this.api.deletePoint(this.id(), d.pointId));
          this.serverPoints.update((pts) => pts.filter((p) => p.id !== d.pointId));
          this.draft.set(null);
        } catch (err) {
          this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
        }
      });
  }

  // ---------------------------------------------------------------- photos

  protected async addPhotos(input: HTMLInputElement): Promise<void> {
    const files = [...(input.files ?? [])];
    input.value = '';
    if (!files.length || !this.draft()) return;
    // Photos attach to a saved point: save the draft first if needed.
    if (this.draft()!.isNew || this.pendingIds().has(this.draft()!.pointId)) {
      if (!(await this.save()) || !this.draft()) return;
    }
    const d = this.draft()!;
    for (const file of files) {
      this.uploading.update((n) => n + 1);
      try {
        const { blob, name } = await downscaleImage(file);
        const photo = await firstValueFrom(this.api.uploadPhoto(this.id(), d.pointId, blob, name));
        this.draft.update((cur) => (cur && cur.pointId === d.pointId ? { ...cur, photos: [...cur.photos, photo] } : cur));
        this.serverPoints.update((pts) =>
          pts.map((p) => (p.id === d.pointId ? { ...p, properties: { ...p.properties, photos: [...p.properties.photos, photo] } } : p)),
        );
      } catch (err) {
        this.snack.open(errorMessage(err, 'Photo upload failed.'), 'OK', { duration: 6000 });
      } finally {
        this.uploading.update((n) => n - 1);
      }
    }
  }

  protected async deletePhoto(photo: Photo): Promise<void> {
    try {
      await firstValueFrom(this.api.deletePhoto(this.id(), photo.id));
      this.draft.update((d) => (d ? { ...d, photos: d.photos.filter((p) => p.id !== photo.id) } : d));
      this.serverPoints.update((pts) =>
        pts.map((p) => ({ ...p, properties: { ...p.properties, photos: p.properties.photos.filter((x) => x.id !== photo.id) } })),
      );
    } catch (err) {
      this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
    }
  }

  private readonly loaders = new Map<string, () => ReturnType<SurveysService['photoBlob']>>();

  protected photoLoader(photo: Photo) {
    let l = this.loaders.get(photo.id);
    if (!l) {
      l = () => this.api.photoBlob(this.id(), photo.id);
      this.loaders.set(photo.id, l);
    }
    return l;
  }

  // ---------------------------------------------------------------- workflow & sync

  protected submit(): void {
    this.saving.set(true);
    this.api.transition(this.id(), 'SUBMIT').subscribe({
      next: (s) => {
        this.survey.set(s);
        this.saving.set(false);
        this.snack.open('Submitted for review. Thank you!', undefined, { duration: 4000 });
      },
      error: (err) => {
        this.saving.set(false);
        this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
      },
    });
  }

  /** Sends queued points one by one. Safe to repeat: the server upserts by point id. */
  protected async sync(): Promise<void> {
    if (!this.online()) return;
    const queue = this.pending();
    if (!queue.length) return;
    let failed = 0;
    let lastError = '';
    for (const p of queue) {
      try {
        const saved = await firstValueFrom(this.api.savePoint(p.surveyId, p.pointId, p.geometry, p.properties));
        this.upsertServerPoint(saved);
        this.outbox.remove(p.pointId);
      } catch (err) {
        if (err instanceof HttpErrorResponse && err.status === 0) {
          this.online.set(false);
          return;
        }
        failed++;
        lastError = errorMessage(err);
      }
    }
    this.syncError.set(failed ? `${failed} point(s) could not be sent: ${lastError}` : null);
    if (queue.length > failed) {
      this.snack.open(`${queue.length - failed} offline point(s) synced`, undefined, { duration: 3000 });
      this.refreshSurvey();
    }
  }

  /** One-line description for the captured-points list. */
  protected summary(p: SurveyPoint): string {
    const a = p.properties;
    if (a.buildingType) return optionLabel(BUILDING_TYPES, a.buildingType);
    if (a.poleCondition) return `Pole: ${optionLabel(POLE_CONDITIONS, a.poleCondition).toLowerCase()}`;
    if (a.obstruction && a.obstruction !== 'NONE') return optionLabel(OBSTRUCTIONS, a.obstruction);
    return 'Point';
  }

  protected centerOnMe(): void {
    this.map()?.centerOnPosition();
  }

  private upsertServerPoint(saved: SurveyPoint): void {
    this.serverPoints.update((pts) => {
      const i = pts.findIndex((p) => p.id === saved.id);
      return i < 0 ? [...pts, saved] : pts.map((p, j) => (j === i ? saved : p));
    });
  }

  /** Keeps status, counts and available actions current (capturing can move ASSIGNED/REJECTED to IN_PROGRESS). */
  private refreshSurvey(): void {
    this.api.get(this.id()).subscribe({ next: (fresh) => this.survey.set(fresh), error: () => {} });
  }

  private toPoint(p: PendingPoint): SurveyPoint {
    return { type: 'Feature', id: p.pointId, geometry: p.geometry, properties: { ...p.properties, surveyId: p.surveyId, photos: [] } };
  }
}

/** ~1 cm: GPS is never better than that. */
function round(v: number): number {
  return Math.round(v * 1e7) / 1e7;
}
