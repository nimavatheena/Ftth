import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import type Feature from 'ol/Feature';
import type { EventsKey } from 'ol/events';
import type OlGeometry from 'ol/geom/Geometry';
import { unByKey } from 'ol/Observable';
import { catchError, finalize, firstValueFrom, forkJoin, of } from 'rxjs';
import { errorMessage, problemOf } from '../../core/api/problem';
import { MAP_CONFIG } from '../../core/config/map.config';
import { BBox, Geometry } from '../../core/geo/geojson';
import { timeAgo } from '../../shared/format';
import { ConfirmData, ConfirmDialog } from '../../shared/ui/confirm-dialog';
import { StatusChip } from '../../shared/ui/status-chip';
import { DashboardService } from '../dashboard/dashboard.service';
import { SurveyStatusChip } from '../../shared/ui/survey-status-chip';
import { SurveysService } from '../surveys/surveys.service';
import { BUILDING_TYPES, optionLabel, SurveyStatus } from '../surveys/survey.models';
import { Project } from '../projects/project.models';
import { ProjectsService } from '../projects/projects.service';
import { FeatureForm } from './feature-form/feature-form';
import { FeatureSearch } from './feature-search/feature-search';
import {
  ASSET_TYPES,
  CABLE_TYPES,
  DrawTool,
  DUCT_TYPES,
  featureLabel,
  FeatureProps,
  LayerId,
  LAYERS,
  layerDef,
  SearchResult,
  typeLabel,
  ZONE_TYPES,
} from './feature.models';
import { LayerPanel, LayerState } from './layer-panel/layer-panel';
import { BaseLayer, MapEngine, measureText } from './map-engine';
import { NetworkService, saveBlob } from './network.service';
import { AnalysisPanel } from './analysis-panel/analysis-panel';
import { ImportDialog, ImportDialogData } from './import-dialog/import-dialog';
import {
  AnalysisResult,
  DEFAULT_LOSS_SETTINGS,
  ExportFormat,
  LossSettings,
  Nearby,
} from './network-logic.models';
import { newFeatureProps } from './feature.models';

interface Selection {
  feature: Feature;
  props: FeatureProps;
  isNew: boolean;
}

const LAYER_STATE_KEY = 'ftth.map.layers';
const BASE_KEY = 'ftth.map.base';
const SURVEY_KEY = 'ftth.map.surveyPoints';

function readStored<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

function store(key: string, value: unknown): void {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    /* storage unavailable: settings just aren't remembered */
  }
}

function isTyping(e: KeyboardEvent): boolean {
  const t = e.target as HTMLElement | null;
  return !!t && (t.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(t.tagName));
}

@Component({
  selector: 'app-map-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatDividerModule,
    MatTooltipModule,
    MatProgressBarModule,
    FeatureForm,
    LayerPanel,
    FeatureSearch,
    AnalysisPanel,
    StatusChip,
    SurveyStatusChip,
  ],
  templateUrl: './map-page.html',
  styleUrl: './map-page.scss',
  host: {
    '(document:keydown)': 'onKey($event)',
    '(window:beforeunload)': 'onBeforeUnload($event)',
  },
})
export class MapPage {
  private readonly projects = inject(ProjectsService);
  private readonly dashboard = inject(DashboardService);
  private readonly network = inject(NetworkService);
  private readonly surveysApi = inject(SurveysService);
  private readonly snack = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly mapConfig = inject(MAP_CONFIG);

  /** ?project= query param (bound by withComponentInputBinding). */
  readonly project = input<string>();

  private readonly mapEl = viewChild<ElementRef<HTMLDivElement>>('mapEl');

  // ---------------------------------------------------------------- state
  protected readonly projectData = signal<Project | null>(null);
  protected readonly loading = signal(false);
  protected readonly loadError = signal<string | null>(null);
  protected readonly recentProjects = signal<Project[] | null>(null);

  protected readonly tool = signal<DrawTool | null>(null);
  protected readonly measureKind = signal<'length' | 'area' | null>(null);
  protected readonly measureResult = signal<string | null>(null);
  protected readonly coords = signal<string | null>(null);

  protected readonly selection = signal<Selection | null>(null);
  protected readonly formDirty = signal(false);
  protected readonly geomDirty = signal(false);
  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly fieldErrors = signal<Record<string, string>>({});
  protected readonly liveMeasure = signal<string | null>(null);
  protected readonly moveMode = signal(false);
  /** Network context lines for the selected feature (connections, container, homes passed). */
  protected readonly context = signal<{ icon: string; text: string; warn?: boolean }[]>([]);
  protected readonly nearby = signal<Nearby[] | null>(null);

  protected readonly showAnalysis = signal(false);
  protected readonly analysis = signal<AnalysisResult | null>(null);
  protected readonly analysisRunning = signal(false);
  protected readonly analysisError = signal<string | null>(null);
  protected readonly lossSettings = signal<LossSettings>(DEFAULT_LOSS_SETTINGS);
  protected readonly exporting = signal(false);

  protected readonly showLayers = signal(typeof window !== 'undefined' && window.innerWidth > 900);
  protected readonly layerStates = signal<LayerState[]>(
    LAYERS.map((l) => ({
      id: l.id,
      visible: true,
      opacity: 1,
      locked: false,
      ...readStored<Partial<Record<LayerId, Partial<LayerState>>>>(LAYER_STATE_KEY, {})[l.id],
    })),
  );
  protected readonly base = signal<BaseLayer>(readStored<BaseLayer>(BASE_KEY, 'osm'));
  protected readonly showSurveyPoints = signal<boolean>(readStored<boolean>(SURVEY_KEY, true));
  /** Properties of the survey point clicked on the map (read-only info card). */
  protected readonly surveyInfo = signal<Record<string, unknown> | null>(null);

  protected readonly canEdit = computed(() => this.projectData()?.canEdit ?? false);
  protected readonly isDirty = computed(() => {
    const s = this.selection();
    return !!s && (s.isNew || this.formDirty() || this.geomDirty());
  });

  protected readonly assetTypes = ASSET_TYPES;
  protected readonly cableTypes = CABLE_TYPES;
  protected readonly ductTypes = DUCT_TYPES;
  protected readonly zoneTypes = ZONE_TYPES;

  protected readonly hint = computed(() => {
    const t = this.tool();
    const sel = this.selection();
    if (this.measureKind()) return 'Click to measure, double-click to finish. Esc to stop.';
    if (t && sel?.isNew) return 'Fill in the attributes and press Enter to save. Drawing continues after saving.';
    if (t) {
      const what = typeLabel(t.layer, t.type).toLowerCase();
      switch (layerDef(t.layer).geometry) {
        case 'Point':
          return `Click on the map to place a ${what}. Esc to stop.`;
        case 'LineString':
          return `Click to start the ${what}, click to add points, double-click to finish. Backspace removes the last point, Esc cancels.`;
        default:
          return `Click the corners of the ${what}, double-click to close it. Backspace removes the last point, Esc cancels.`;
      }
    }
    if (sel) return this.canEdit() ? 'Drag points or vertices to reshape. Snapping to other features is on.' : '';
    return this.canEdit() ? 'Pick a drawing tool, or click a feature to edit it.' : 'Read-only. Click a feature to see its attributes.';
  });

  private engine?: MapEngine;
  private featureChangeKey?: EventsKey;
  private originalGeometry?: OlGeometry;

  constructor() {
    const destroyRef = inject(DestroyRef);
    destroyRef.onDestroy(() => this.disposeEngine());

    effect(() => {
      const id = this.project();
      untracked(() => (id ? this.openProject(id) : this.showPicker()));
    });
  }

  // ---------------------------------------------------------------- project loading

  private showPicker(): void {
    this.disposeEngine();
    this.projectData.set(null);
    this.projects
      .list({ q: '', status: null, page: 0, size: 12, sort: 'updatedAt,desc' })
      .pipe(catchError(() => of({ content: [] as Project[] })))
      .subscribe((p) => this.recentProjects.set(p.content));
  }

  private openProject(id: string): void {
    this.disposeEngine();
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({ project: this.projects.get(id), summary: this.dashboard.summary(id) })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ project, summary }) => {
          this.projectData.set(project);
          const extent = summary.projectExtents[0]?.bbox ?? null;
          afterNextRender(() => this.initEngine(project, extent), { injector: this.injector });
        },
        error: (err) => this.loadError.set(errorMessage(err, 'This project could not be opened.')),
      });
  }

  private initEngine(project: Project, extent: BBox | null): void {
    const el = this.mapEl()?.nativeElement;
    if (!el) return;
    const engine = new MapEngine(el, {
      canEdit: project.canEdit,
      satellite: this.mapConfig.satellite,
      load: (layer, bbox) => firstValueFrom(this.network.list(project.id, layer, bbox)),
      allowSelectionChange: () => {
        if (this.isDirty()) this.snack.open('Save or discard your changes first.', undefined, { duration: 2500 });
        return !this.isDirty();
      },
      onSelect: (f) => (f ? this.openSelection(f, false) : this.closeSelection()),
      onDrawEnd: (f) => this.openSelection(f, true),
      onGeometryEdited: (f) => {
        if (this.selection()?.feature === f) this.geomDirty.set(true);
      },
      onPointer: (ll) => this.coords.set(ll ? `${ll[1].toFixed(6)}, ${ll[0].toFixed(6)}` : null),
      onMeasure: (text) => this.measureResult.set(text),
      loadSurveyPoints: (bbox) => firstValueFrom(this.surveysApi.projectPoints(project.id, bbox)) as Promise<never>,
      onSurveyPointClick: (props) => this.surveyInfo.set(props),
      onLoadError: () => this.snack.open("Some features couldn't be loaded. Pan or zoom to retry.", undefined, { duration: 4000 }),
    });
    this.engine = engine;
    this.layerStates().forEach((s) => engine.setLayerState(s.id, s));
    engine.setBaseLayer(this.base());
    engine.setSurveyPointsVisible(this.showSurveyPoints());
    engine.setBoundary(project.boundary);
    if (extent) engine.fitBBox(extent, 17);
    store('ftth.map.lastProject', project.id);
  }

  private disposeEngine(): void {
    this.closeSelection(false);
    this.engine?.dispose();
    this.engine = undefined;
    this.tool.set(null);
    this.measureKind.set(null);
  }

  // ---------------------------------------------------------------- selection & editing

  private openSelection(feature: Feature, isNew: boolean): void {
    if (this.featureChangeKey) unByKey(this.featureChangeKey);
    const { geometry: _g, ...rest } = feature.getProperties();
    const props = rest as FeatureProps;
    this.originalGeometry = feature.getGeometry()?.clone();
    this.selection.set({ feature, props, isNew });
    this.formDirty.set(false);
    this.geomDirty.set(false);
    this.formError.set(null);
    this.fieldErrors.set({});
    this.setMoveMode(false);
    this.updateLiveMeasure(feature, isNew);
    this.featureChangeKey = feature.on('change', () => this.updateLiveMeasure(feature, this.selection()?.isNew ?? false));
    this.updateContext(props, isNew, feature);
  }

  private updateLiveMeasure(feature: Feature, isNew: boolean): void {
    const geom = feature.getGeometry();
    const live = geom && geom.getType() !== 'Point' && (isNew || this.geomDirty());
    this.liveMeasure.set(live ? measureText(geom) : null);
  }

  private closeSelection(resume = true): void {
    if (this.featureChangeKey) unByKey(this.featureChangeKey);
    this.featureChangeKey = undefined;
    this.selection.set(null);
    this.formDirty.set(false);
    this.geomDirty.set(false);
    this.liveMeasure.set(null);
    this.setMoveMode(false);
    this.engine?.setSelected(null);
    if (resume && this.tool()) this.engine?.resumeDraw();
  }

  protected setMoveMode(on: boolean): void {
    this.moveMode.set(on);
    this.engine?.setMoveMode(on);
  }

  protected save(props: FeatureProps): void {
    const sel = this.selection();
    const project = this.projectData();
    if (!sel || !project || !this.engine) return;
    const geometry = this.engine.toApiGeometry(sel.feature) as unknown as Geometry;
    const layer = props.layer;
    const request = sel.isNew
      ? this.network.create(project.id, layer, geometry, props)
      : this.network.update(project.id, layer, String(sel.feature.getId()), geometry, props);

    this.saving.set(true);
    this.formError.set(null);
    this.fieldErrors.set({});
    request.pipe(finalize(() => this.saving.set(false))).subscribe({
      next: (saved) => {
        this.engine?.applyApiFeature(sel.feature, saved);
        this.snack.open(`Saved ${featureLabel(saved.properties)}`, undefined, { duration: 2000 });
        if (this.tool()) this.closeSelection();
        else this.openSelection(sel.feature, false);
      },
      error: (err) => {
        const problem = problemOf(err);
        if (problem?.status === 409) {
          this.formError.set('Someone else changed this feature since you opened it.');
          this.snack
            .open('This feature was changed by someone else.', 'Load their version', { duration: 10000 })
            .onAction()
            .subscribe(() => this.reloadSelected());
          return;
        }
        if (problem?.errors && Object.keys(problem.errors).length) {
          this.fieldErrors.set(problem.errors);
        }
        this.formError.set(errorMessage(err));
      },
    });
  }

  private reloadSelected(): void {
    const sel = this.selection();
    const project = this.projectData();
    if (!sel || sel.isNew || !project) return;
    this.network.get(project.id, sel.props.layer, String(sel.feature.getId())).subscribe({
      next: (fresh) => {
        this.engine?.applyApiFeature(sel.feature, fresh);
        this.openSelection(sel.feature, false);
      },
      error: (err) => this.snack.open(errorMessage(err), 'OK', { duration: 5000 }),
    });
  }

  protected cancel(): void {
    const sel = this.selection();
    if (!sel) return;
    if (sel.isNew) {
      this.engine?.remove(sel.feature);
    } else if (this.originalGeometry) {
      sel.feature.setGeometry(this.originalGeometry);
    }
    this.closeSelection();
  }

  protected remove(): void {
    const sel = this.selection();
    const project = this.projectData();
    if (!sel || !project) return;
    if (sel.isNew) {
      this.cancel();
      return;
    }
    const data: ConfirmData = {
      title: `Delete ${featureLabel(sel.props)}?`,
      message: 'It will be removed from the network design. This cannot be undone.',
      confirmLabel: 'Delete',
      destructive: true,
    };
    this.dialog
      .open(ConfirmDialog, { data, width: '400px' })
      .afterClosed()
      .subscribe((ok) => {
        if (!ok) return;
        this.saving.set(true);
        this.network
          .delete(project.id, sel.props.layer, String(sel.feature.getId()))
          .pipe(finalize(() => this.saving.set(false)))
          .subscribe({
            next: () => {
              this.engine?.remove(sel.feature);
              this.closeSelection();
              this.snack.open(`Deleted ${featureLabel(sel.props)}`, undefined, { duration: 2500 });
            },
            error: (err) => this.formError.set(errorMessage(err)),
          });
      });
  }

  // ---------------------------------------------------------------- network context

  private updateContext(props: FeatureProps, isNew: boolean, feature: Feature): void {
    this.nearby.set(null);
    if (isNew) {
      this.context.set([]);
      return;
    }
    const name = (id: unknown): string => {
      const f = typeof id === 'string' ? this.engine?.find('assets', id) : null;
      return f ? featureLabel(f.getProperties() as FeatureProps) : 'an asset outside the visible area';
    };
    const lines: { icon: string; text: string; warn?: boolean }[] = [];
    if (props.layer === 'cables' || props.layer === 'ducts') {
      lines.push(props['fromAssetId']
        ? { icon: 'trip_origin', text: `From ${name(props['fromAssetId'])}` }
        : { icon: 'link_off', text: 'Start is not connected to an asset', warn: true });
      lines.push(props['toAssetId']
        ? { icon: 'flag', text: `To ${name(props['toAssetId'])}` }
        : { icon: 'link_off', text: 'End is not connected to an asset', warn: true });
    } else if (props.layer === 'assets' && props['parentAssetId']) {
      lines.push({ icon: 'inventory_2', text: `Inside ${name(props['parentAssetId'])}` });
    } else if (props.layer === 'zones' && typeof props['homesPassed'] === 'number') {
      lines.push({ icon: 'home', text: `${props['homesPassed']} home(s) passed` });
    }
    this.context.set(lines);

    // Customers: suggest the closest distribution boxes to connect to.
    const project = this.projectData();
    if (props.layer === 'assets' && props['assetType'] === 'CUSTOMER' && project) {
      const [lon, lat] = (this.engine!.toApiGeometry(feature) as unknown as { coordinates: [number, number] }).coordinates;
      this.network.nearest(project.id, lon, lat, ['FAT'], undefined, 3).subscribe({
        next: (n) => {
          if (this.selection()?.feature === feature) this.nearby.set(n);
        },
        error: () => this.nearby.set(null),
      });
    }
  }

  /** Draws a straight drop cable from the chosen FAT to the selected customer. */
  protected connectDrop(fat: Nearby): void {
    const sel = this.selection();
    const project = this.projectData();
    if (!sel || !project || !this.engine) return;
    const customer = (this.engine.toApiGeometry(sel.feature) as unknown as { coordinates: [number, number] }).coordinates;
    const props = { ...newFeatureProps({ layer: 'cables', type: 'DROP' }), coreCount: 2, name: null };
    this.saving.set(true);
    this.network
      .create(project.id, 'cables', { type: 'LineString', coordinates: [[fat.lon, fat.lat], customer] }, props)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (cable) => {
          this.engine?.addApiFeature(cable);
          this.snack.open(`Drop cable drawn from ${fat.name ?? fat.code ?? 'FAT'} (${Math.round(cable.properties.lengthM ?? 0)} m)`, undefined, { duration: 3000 });
          this.nearby.set(null);
        },
        error: (err) => this.formError.set(errorMessage(err)),
      });
  }

  // ---------------------------------------------------------------- analysis

  protected toggleAnalysis(): void {
    const open = !this.showAnalysis();
    this.showAnalysis.set(open);
    if (open && !this.analysis()) this.runAnalysis(this.lossSettings());
    if (!open) this.engine?.setAnalysisMarkers([]);
  }

  protected runAnalysis(settings: LossSettings): void {
    const project = this.projectData();
    if (!project) return;
    this.lossSettings.set(settings);
    this.analysisRunning.set(true);
    this.analysisError.set(null);
    this.network
      .analysis(project.id, settings)
      .pipe(finalize(() => this.analysisRunning.set(false)))
      .subscribe({
        next: (r) => {
          this.analysis.set(r);
          this.engine?.setAnalysisMarkers(
            r.issues.filter((i) => i.featureId).map((i) => ({ lon: i.lon, lat: i.lat, severity: i.severity })),
          );
        },
        error: (err) => this.analysisError.set(errorMessage(err)),
      });
  }

  protected locate(e: { layer: 'assets' | 'cables' | null; id: string | null; lon: number; lat: number }): void {
    if (!this.engine) return;
    const d = 0.0008;
    this.engine.fitBBox([e.lon - d, e.lat - d, e.lon + d, e.lat + d], 19);
    if (e.layer && e.id) {
      this.engine.selectWhenLoaded(e.layer, e.id, (f) => {
        if (this.isDirty() || this.tool() || this.measureKind()) return;
        this.engine?.setSelected(f);
        this.openSelection(f, false);
      });
    }
  }

  // ---------------------------------------------------------------- import / export

  protected exportAs(format: ExportFormat): void {
    const project = this.projectData();
    if (!project) return;
    this.exporting.set(true);
    this.network
      .export(project.id, format)
      .pipe(finalize(() => this.exporting.set(false)))
      .subscribe({
        next: ({ blob, fileName }) => saveBlob(blob, fileName),
        error: (err) => this.snack.open(errorMessage(err, 'Export failed.'), 'OK', { duration: 6000 }),
      });
  }

  protected openImport(): void {
    const project = this.projectData();
    if (!project) return;
    if (this.isDirty()) return this.warnDirty();
    const data: ImportDialogData = { projectId: project.id };
    this.dialog
      .open(ImportDialog, { data, width: '600px', maxWidth: '96vw' })
      .afterClosed()
      .subscribe((imported) => {
        if (!imported) return;
        this.closeSelection(false);
        this.engine?.reloadAll();
        this.analysis.set(null);
        this.engine?.setAnalysisMarkers([]);
        this.snack.open('Import complete', undefined, { duration: 3000 });
      });
  }

  // ---------------------------------------------------------------- tools

  protected selectMode(): void {
    if (this.isDirty()) return this.warnDirty();
    this.engine?.stopDraw();
    this.engine?.stopMeasure();
    this.tool.set(null);
    this.measureKind.set(null);
    this.closeSelection(false);
  }

  protected startDraw(layer: LayerId, type: string): void {
    if (this.isDirty()) return this.warnDirty();
    this.closeSelection(false);
    this.measureKind.set(null);
    this.ensureVisible(layer);
    this.engine?.startDraw({ layer, type });
    this.tool.set({ layer, type });
  }

  protected startMeasure(kind: 'length' | 'area'): void {
    if (this.isDirty()) return this.warnDirty();
    this.closeSelection(false);
    this.tool.set(null);
    this.engine?.startMeasure(kind);
    this.measureKind.set(kind);
  }

  protected isTool(layer: LayerId): boolean {
    return this.tool()?.layer === layer;
  }

  protected toolLabel(): string {
    const t = this.tool();
    return t ? typeLabel(t.layer, t.type) : '';
  }

  private warnDirty(): void {
    this.snack.open('Save or discard your changes first.', undefined, { duration: 2500 });
  }

  // ---------------------------------------------------------------- layers & search

  protected changeLayer(e: { id: LayerId; patch: Partial<LayerState> }): void {
    this.layerStates.update((all) => all.map((s) => (s.id === e.id ? { ...s, ...e.patch } : s)));
    const state = this.layerStates().find((s) => s.id === e.id)!;
    this.engine?.setLayerState(e.id, state);
    const sel = this.selection();
    if (sel && sel.props.layer === e.id && (state.locked || !state.visible) && !this.isDirty()) this.closeSelection();
    store(LAYER_STATE_KEY, Object.fromEntries(this.layerStates().map((s) => [s.id, s])));
  }

  protected changeBase(base: BaseLayer): void {
    this.base.set(base);
    this.engine?.setBaseLayer(base);
    store(BASE_KEY, base);
  }

  protected toggleSurveyPoints(visible: boolean): void {
    this.showSurveyPoints.set(visible);
    this.engine?.setSurveyPointsVisible(visible);
    if (!visible) this.surveyInfo.set(null);
    store(SURVEY_KEY, visible);
  }

  protected surveyStatus(p: Record<string, unknown>): SurveyStatus {
    return p['surveyStatus'] as SurveyStatus;
  }

  protected buildingLabel(v: unknown): string {
    return optionLabel(BUILDING_TYPES, v as string | null);
  }

  private ensureVisible(layer: LayerId): void {
    const s = this.layerStates().find((x) => x.id === layer);
    if (s && (!s.visible || s.locked)) this.changeLayer({ id: layer, patch: { visible: true, locked: false } });
  }

  protected goTo(r: SearchResult): void {
    if (!this.engine) return;
    this.ensureVisible(r.layer);
    this.engine.fitBBox(r.bbox, r.layer === 'assets' ? 19 : 18);
    this.engine.selectWhenLoaded(r.layer, r.id, (f) => {
      if (this.isDirty() || this.tool() || this.measureKind()) return;
      this.engine?.setSelected(f);
      this.openSelection(f, false);
    });
  }

  protected openProjectFromPicker(id: string): void {
    void this.router.navigate(['/map'], { queryParams: { project: id } });
  }

  protected ago(iso: string): string {
    return timeAgo(iso);
  }

  // ---------------------------------------------------------------- keyboard / leaving

  protected onKey(e: KeyboardEvent): void {
    if (!this.engine) return;
    if (e.key === 'Escape') {
      if (this.engine.abortSketch()) return;
      if (this.selection()) {
        if (!this.isDirty()) this.closeSelection();
        return;
      }
      if (this.tool() || this.measureKind()) this.selectMode();
      return;
    }
    if (isTyping(e)) return;
    if (e.key === 'Backspace' && this.tool() && !this.selection()) {
      this.engine.removeLastPoint();
      e.preventDefault();
    } else if (e.key === 'Delete' && this.selection() && this.canEdit()) {
      this.remove();
    }
  }

  protected onBeforeUnload(e: BeforeUnloadEvent): void {
    if (this.isDirty()) e.preventDefault();
  }

  /** Used by the route's canDeactivate guard. */
  canLeave(): boolean {
    return !this.isDirty() || window.confirm('You have unsaved changes on the map. Leave and discard them?');
  }
}
