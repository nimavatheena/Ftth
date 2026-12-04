import {
  afterNextRender,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';
import Feature from 'ol/Feature';
import type OlMap from 'ol/Map';
import Point from 'ol/geom/Point';
import { circular } from 'ol/geom/Polygon';
import VectorLayer from 'ol/layer/Vector';
import { fromLonLat, toLonLat } from 'ol/proj';
import VectorSource from 'ol/source/Vector';
import { Circle, Fill, Stroke, Style } from 'ol/style';
import { isEmpty } from 'ol/extent';
import { GpsFix } from '../../../core/geo/geolocation.service';
import { PolygonGeometry } from '../../../core/geo/geojson';
import { createBaseMap, fromApiGeometry } from '../../../shared/map/map-utils';
import { surveyPointStyle } from '../survey-marker';
import { SURVEY_STATUS_STYLE, SurveyPoint, SurveyStatus } from '../survey.models';

const areaStyle = new Style({
  stroke: new Stroke({ color: '#191919', width: 2, lineDash: [6, 6] }),
  fill: new Fill({ color: 'rgba(25, 25, 25, 0.04)' }),
});

/** Survey area + captured points (+ the device position while capturing). */
@Component({
  selector: 'app-survey-map',
  template: `<div #mapEl class="map" [style.height]="height()" role="application" aria-label="Survey map"></div>`,
  styles: `
    :host { display: block; position: relative; border-radius: 12px; overflow: hidden; }
    .map { width: 100%; }
  `,
})
export class SurveyMap {
  readonly area = input<PolygonGeometry | null>(null);
  readonly points = input<SurveyPoint[]>([]);
  /** Points still in the offline outbox (drawn hollow). */
  readonly pendingIds = input<ReadonlySet<string>>(new Set());
  readonly status = input.required<SurveyStatus>();
  readonly position = input<GpsFix | null>(null);
  readonly selectedId = input<string | null>(null);
  /** When true, a tap on the map emits `placed` (manual placement without GPS). */
  readonly placeMode = input(false);
  readonly height = input('320px');

  readonly pointClick = output<string>();
  readonly placed = output<[number, number]>();

  private readonly mapEl = viewChild.required<ElementRef<HTMLDivElement>>('mapEl');
  private map?: OlMap;
  private readonly areaSource = new VectorSource();
  private readonly pointSource = new VectorSource();
  private readonly gpsSource = new VectorSource();
  private fitted = false;

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const map = createBaseMap(this.mapEl().nativeElement, { wheelZoom: true });
      map.addLayer(new VectorLayer({ source: this.areaSource, style: areaStyle }));
      map.addLayer(new VectorLayer({ source: this.gpsSource, style: (f) => this.gpsStyle(f as Feature) }));
      map.addLayer(new VectorLayer({ source: this.pointSource, style: (f) => this.pointStyle(f as Feature) }));
      map.on('singleclick', (e) => {
        if (this.placeMode()) {
          this.placed.emit(toLonLat(e.coordinate) as [number, number]);
          return;
        }
        const f = map.forEachFeatureAtPixel(e.pixel, (feat) => feat, {
          layerFilter: (l) => l.getSource() === this.pointSource,
          hitTolerance: 8,
        });
        if (f) this.pointClick.emit(f.getId() as string);
      });
      this.map = map;
      this.renderArea();
      this.renderPoints();
      this.renderGps();
      destroyRef.onDestroy(() => map.setTarget(undefined));
    });

    effect(() => {
      this.area();
      if (this.map) this.renderArea();
    });
    effect(() => {
      this.points();
      this.pendingIds();
      this.status();
      this.selectedId();
      if (this.map) this.renderPoints();
    });
    effect(() => {
      this.position();
      if (this.map) this.renderGps();
    });
    effect(() => {
      const el = this.map?.getTargetElement();
      if (el) el.style.cursor = this.placeMode() ? 'crosshair' : '';
    });
  }

  /** Pans to the current GPS position. */
  centerOnPosition(): void {
    const p = this.position();
    if (p && this.map) this.map.getView().animate({ center: fromLonLat([p.lon, p.lat]), zoom: Math.max(this.map.getView().getZoom() ?? 17, 17) });
  }

  private renderArea(): void {
    this.areaSource.clear();
    const a = this.area();
    if (a) this.areaSource.addFeature(new Feature(fromApiGeometry(a)));
    this.fitOnce();
  }

  private renderPoints(): void {
    this.pointSource.clear();
    for (const p of this.points()) {
      const f = new Feature(new Point(fromLonLat(p.geometry.coordinates)));
      f.setId(p.id);
      this.pointSource.addFeature(f);
    }
    this.fitOnce();
    this.pointSource.changed();
  }

  private renderGps(): void {
    this.gpsSource.clear();
    const p = this.position();
    if (!p) return;
    const accuracy = circular([p.lon, p.lat], Math.max(p.accuracy, 1), 48).transform('EPSG:4326', 'EPSG:3857');
    const ring = new Feature(accuracy);
    ring.set('kind', 'accuracy');
    const dot = new Feature(new Point(fromLonLat([p.lon, p.lat])));
    dot.set('kind', 'dot');
    this.gpsSource.addFeatures([ring, dot]);
    if (!this.fitted && this.areaSource.isEmpty() && this.pointSource.isEmpty()) {
      this.map?.getView().setCenter(fromLonLat([p.lon, p.lat]));
      this.map?.getView().setZoom(17);
      this.fitted = true;
    }
  }

  private fitOnce(): void {
    if (this.fitted || !this.map) return;
    const extent = this.areaSource.isEmpty() ? this.pointSource.getExtent() : this.areaSource.getExtent();
    if (extent && !isEmpty(extent)) {
      this.map.getView().fit(extent, { padding: [32, 32, 32, 32], maxZoom: 18 });
      this.fitted = true;
    }
  }

  /** Saved points use the status glyph markers (as on the network map); queued ones are hollow and dashed. */
  private pointStyle(f: Feature): Style {
    const selected = f.getId() === this.selectedId();
    if (!this.pendingIds().has(f.getId() as string)) return surveyPointStyle(this.status(), selected);
    const color = SURVEY_STATUS_STYLE[this.status()].color;
    return new Style({
      image: new Circle({
        radius: selected ? 11 : 9,
        fill: new Fill({ color: '#ffffff' }),
        stroke: new Stroke({ color, width: 3, lineDash: [3, 3] }),
      }),
      zIndex: selected ? 2 : 1,
    });
  }

  private gpsStyle(f: Feature): Style {
    return f.get('kind') === 'accuracy'
      ? new Style({ fill: new Fill({ color: 'rgba(37, 125, 224, 0.12)' }), stroke: new Stroke({ color: 'rgba(37, 125, 224, 0.5)', width: 1 }) })
      : new Style({ image: new Circle({ radius: 7, fill: new Fill({ color: '#257de0' }), stroke: new Stroke({ color: '#ffffff', width: 3 }) }) });
  }
}
