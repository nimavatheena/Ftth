import {
  afterNextRender,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import Feature from 'ol/Feature';
import type OlMap from 'ol/Map';
import { fromExtent } from 'ol/geom/Polygon';
import VectorLayer from 'ol/layer/Vector';
import { transformExtent } from 'ol/proj';
import VectorSource from 'ol/source/Vector';
import { isEmpty } from 'ol/extent';
import { BBox, PolygonGeometry } from '../../core/geo/geojson';
import { areaStyle, createBaseMap, fromApiGeometry } from './map-utils';

export interface MapArea {
  id: string;
  name: string;
  /** Drawn as-is when present… */
  geometry?: PolygonGeometry | null;
  /** …otherwise as a rectangle. */
  bbox?: BBox | null;
}

/**
 * Small overview map: project areas as outlined shapes, fitted into view.
 * Hover shows the name; click emits the id (when `selectable`).
 */
@Component({
  selector: 'app-extent-map',
  template: `
    <div #mapEl class="map" [style.height.px]="height()" role="region" [attr.aria-label]="ariaLabel()"></div>
    @if (areas().length === 0) {
      <div class="empty">{{ emptyText() }}</div>
    }
    @if (hovered(); as name) {
      <div class="hover-label">{{ name }}</div>
    }
  `,
  styles: `
    :host { display: block; position: relative; border-radius: 12px; overflow: hidden; }
    .map { width: 100%; }
    .empty, .hover-label {
      position: absolute;
      left: 12px;
      padding: 6px 10px;
      border-radius: 8px;
      background: var(--viz-surface);
      color: var(--viz-ink);
      font: var(--mat-sys-body-small);
      box-shadow: 0 2px 8px rgb(0 0 0 / 15%);
    }
    .empty { right: 12px; bottom: 12px; color: var(--viz-ink-2); }
    .hover-label { top: 12px; font-weight: 500; }
  `,
})
export class ExtentMap {
  readonly areas = input.required<MapArea[]>();
  readonly height = input(280);
  readonly selectable = input(false);
  readonly emptyText = input('Nothing to show on the map yet.');
  readonly ariaLabel = input('Map of project areas');
  readonly select = output<string>();

  private readonly mapEl = viewChild.required<ElementRef<HTMLDivElement>>('mapEl');
  protected readonly hovered = signal<string | null>(null);

  private map?: OlMap;
  private readonly source = new VectorSource();

  constructor() {
    const destroyRef = inject(DestroyRef);

    afterNextRender(() => {
      const map = createBaseMap(this.mapEl().nativeElement, { wheelZoom: false });
      map.addLayer(new VectorLayer({ source: this.source, style: (f) => areaStyle(f.get('hover') === true) }));

      let last: Feature | null = null;
      map.on('pointermove', (e) => {
        const f = (map.forEachFeatureAtPixel(e.pixel, (feat) => feat as Feature) ?? null) as Feature | null;
        if (f !== last) {
          last?.set('hover', false);
          f?.set('hover', true);
          last = f;
          this.hovered.set(f ? (f.get('name') as string) : null);
          const el = map.getTargetElement();
          if (el) el.style.cursor = f && this.selectable() ? 'pointer' : '';
        }
      });
      map.on('click', (e) => {
        const f = map.forEachFeatureAtPixel(e.pixel, (feat) => feat);
        if (f && this.selectable()) this.select.emit(f.getId() as string);
      });

      this.map = map;
      this.render(this.areas());
      destroyRef.onDestroy(() => map.setTarget(undefined));
    });

    effect(() => {
      const areas = this.areas();
      if (this.map) this.render(areas);
    });
  }

  private render(areas: MapArea[]): void {
    this.source.clear();
    for (const a of areas) {
      const geom = a.geometry
        ? fromApiGeometry(a.geometry)
        : a.bbox
          ? fromExtent(transformExtent(a.bbox, 'EPSG:4326', 'EPSG:3857'))
          : null;
      if (!geom) continue;
      const f = new Feature({ geometry: geom, name: a.name });
      f.setId(a.id);
      this.source.addFeature(f);
    }
    const extent = this.source.getExtent();
    if (this.map && extent && !isEmpty(extent)) {
      this.map.getView().fit(extent, { padding: [32, 32, 32, 32], maxZoom: 16, duration: 0 });
    }
  }
}
