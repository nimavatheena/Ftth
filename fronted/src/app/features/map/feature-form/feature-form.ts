import { DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, output, untracked } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { startWith } from 'rxjs';
import {
  CORE_COUNTS,
  FeatureProps,
  FeatureStatus,
  featureLabel,
  featureType,
  FIBER_TYPES,
  formatArea,
  formatLength,
  INSTALLATIONS,
  layerDef,
  SPLITTER_RATIOS,
  STATUSES,
} from '../feature.models';
import { Nearby } from '../network-logic.models';

type Num = number | null;

/** Attribute form for one feature. Shows only the fields relevant to its layer and type. */
@Component({
  selector: 'app-feature-form',
  imports: [
    DecimalPipe,
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatTooltipModule,
    MatProgressBarModule,
  ],
  templateUrl: './feature-form.html',
  styleUrl: './feature-form.scss',
})
export class FeatureForm {
  readonly props = input.required<FeatureProps>();
  readonly isNew = input(false);
  readonly canEdit = input(false);
  readonly saving = input(false);
  readonly error = input<string | null>(null);
  readonly fieldErrors = input<Record<string, string>>({});
  /** Live geodesic length/area while the geometry is being edited (null = use saved value). */
  readonly liveMeasure = input<string | null>(null);
  readonly geometryDirty = input(false);
  readonly moveMode = input(false);
  /** Network context computed by the page, e.g. "Connects: OLT-1 → FDT-1". `warn` marks a problem. */
  readonly context = input<{ icon: string; text: string; warn?: boolean }[]>([]);
  /** For customer premises: nearest distribution boxes, closest first. */
  readonly nearby = input<Nearby[] | null>(null);

  readonly connectDrop = output<Nearby>();
  readonly save = output<FeatureProps>();
  readonly cancel = output<void>();
  readonly remove = output<void>();
  readonly dirtyChange = output<boolean>();
  readonly moveModeChange = output<boolean>();

  protected readonly statuses = STATUSES;
  protected readonly ratios = SPLITTER_RATIOS;
  protected readonly fiberTypes = FIBER_TYPES;
  protected readonly coreCounts = CORE_COUNTS;
  protected readonly installations = INSTALLATIONS;

  protected readonly form = inject(NonNullableFormBuilder).group({
    type: ['', Validators.required],
    name: ['', Validators.maxLength(150)],
    code: ['', Validators.maxLength(50)],
    status: ['PLANNED' as FeatureStatus],
    notes: ['', Validators.maxLength(4000)],
    capacity: [null as Num, Validators.min(1)],
    splitterRatio: [null as string | null],
    homesCount: [null as Num, Validators.min(0)],
    address: ['', Validators.maxLength(255)],
    coreCount: [null as Num, Validators.min(1)],
    fiberType: ['G.652D'],
    installation: [null as string | null],
    slackM: [null as Num, Validators.min(0)],
    diameterMm: [null as Num, Validators.min(1)],
    subDuctCount: [null as Num, Validators.min(0)],
    material: ['', Validators.maxLength(30)],
    depthM: [null as Num, Validators.min(0)],
  });

  protected readonly layer = computed(() => this.props().layer);
  protected readonly def = computed(() => layerDef(this.layer()));
  protected readonly type = toSignal(
    this.form.controls.type.valueChanges.pipe(startWith(this.form.controls.type.value)),
    { requireSync: true },
  );
  protected readonly title = computed(() => featureLabel(this.props()));
  protected readonly measureText = computed(() => {
    const live = this.liveMeasure();
    if (live) return live;
    const p = this.props();
    if (typeof p.lengthM === 'number') return formatLength(p.lengthM);
    if (typeof p.areaM2 === 'number') return formatArea(p.areaM2);
    return null;
  });
  protected readonly canMove = computed(() => this.canEdit() && this.layer() !== 'assets');

  constructor() {
    effect(() => {
      const p = this.props();
      const editable = this.canEdit();
      untracked(() => this.load(p, editable));
    });

    effect(() => {
      const errors = this.fieldErrors();
      untracked(() => {
        for (const [field, message] of Object.entries(errors)) {
          const control = this.form.get(field === this.def().typeKey ? 'type' : field);
          control?.setErrors({ server: message });
          control?.markAsTouched();
        }
      });
    });

    // Type-specific fields don't survive a type change.
    this.form.controls.type.valueChanges.pipe(takeUntilDestroyed()).subscribe((t) => {
      if (this.layer() !== 'assets') return;
      if (t !== 'SPLITTER') this.form.controls.splitterRatio.setValue(null, { emitEvent: false });
      else if (!this.form.controls.splitterRatio.value) this.form.controls.splitterRatio.setValue('1:8');
      if (t !== 'CUSTOMER') this.form.controls.homesCount.setValue(null, { emitEvent: false });
    });

    this.form.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.dirtyChange.emit(this.form.dirty));
  }

  protected submit(): void {
    if (!this.canEdit()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const p = this.props();
    const blank = (s: string) => (s.trim() ? s.trim() : null);
    const out: FeatureProps = {
      layer: p.layer,
      code: blank(v.code),
      name: blank(v.name),
      status: v.status,
      notes: blank(v.notes),
      [this.def().typeKey]: v.type,
      version: p.version,
    };
    switch (p.layer) {
      case 'assets':
        out['capacity'] = v.capacity;
        out['splitterRatio'] = v.type === 'SPLITTER' ? v.splitterRatio : null;
        out['homesCount'] = v.type === 'CUSTOMER' ? v.homesCount : null;
        out['address'] = blank(v.address);
        break;
      case 'cables':
        out['coreCount'] = v.coreCount;
        out['fiberType'] = v.fiberType;
        out['installation'] = v.installation;
        out['slackM'] = v.slackM;
        break;
      case 'ducts':
        out['diameterMm'] = v.diameterMm;
        out['subDuctCount'] = v.subDuctCount;
        out['material'] = blank(v.material);
        out['depthM'] = v.depthM;
        break;
    }
    this.save.emit(out);
  }

  /** Save is offered for new features, or when the attributes or the geometry changed. */
  protected canSave(): boolean {
    return this.canEdit() && (this.isNew() || this.form.dirty || this.geometryDirty());
  }

  private load(p: FeatureProps, editable: boolean): void {
    const num = (k: string): Num => (typeof p[k] === 'number' ? (p[k] as number) : null);
    const str = (k: string): string => (typeof p[k] === 'string' ? (p[k] as string) : '');
    this.form.reset({
      type: featureType(p),
      name: p.name ?? '',
      code: p.code ?? '',
      status: p.status ?? 'PLANNED',
      notes: p.notes ?? '',
      capacity: num('capacity'),
      splitterRatio: (p['splitterRatio'] as string | null) ?? null,
      homesCount: num('homesCount'),
      address: str('address'),
      coreCount: num('coreCount'),
      fiberType: str('fiberType') || 'G.652D',
      installation: (p['installation'] as string | null) ?? null,
      slackM: num('slackM'),
      diameterMm: num('diameterMm'),
      subDuctCount: num('subDuctCount'),
      material: str('material'),
      depthM: num('depthM'),
    });
    this.form.markAsPristine();
    if (editable) this.form.enable({ emitEvent: false });
    else this.form.disable({ emitEvent: false });
    this.dirtyChange.emit(false);
  }
}
