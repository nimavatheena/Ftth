import {
  afterNextRender,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  input,
  model,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import Feature from 'ol/Feature';
import type OlMap from 'ol/Map';
import Draw from 'ol/interaction/Draw';
import Modify from 'ol/interaction/Modify';
import VectorLayer from 'ol/layer/Vector';
import { fromLonLat } from 'ol/proj';
import VectorSource from 'ol/source/Vector';
import type Polygon from 'ol/geom/Polygon';
import { getArea } from 'ol/sphere';
import { PolygonGeometry } from '../../../core/geo/geojson';
import { areaStyle, createBaseMap, fromApiGeometry, toApiGeometry } from '../../../shared/map/map-utils';

/**
 * Draw / reshape / clear one project boundary polygon. Two-way bound: [(value)].
 * Click "Draw boundary", click the corners, double-click to finish. Drag vertices to reshape.
 */
@Component({
  selector: 'app-boundary-editor',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule],
  template: `
    <div class="toolbar">
      @if (!disabled()) {
        <button mat-stroked-button type="button" (click)="startDraw()" [disabled]="drawing()">
          <mat-icon>pentagon</mat-icon>
          {{ value() ? 'Redraw ' + noun() : 'Draw ' + noun() }}
        </button>
        @if (value()) {
          <button mat-button type="button" (click)="clear()">
            <mat-icon>delete</mat-icon>
            Clear
          </button>
        }
      }
      <span class="spacer"></span>
      <button mat-icon-button type="button" (click)="locate()" matTooltip="Go to my location" aria-label="Go to my location">
        <mat-icon>my_location</mat-icon>
      </button>
    </div>
    <div #mapEl class="map" role="application" aria-label="Project boundary map"></div>
    <p class="hint" aria-live="polite">
      @if (drawing()) {
        Click to add corners, double-click to finish. Press Esc to cancel.
      } @else if (value()) {
        Area ≈ {{ areaText() }}. Drag the corners to adjust.
      } @else if (!disabled()) {
        Optional. Pan and zoom to the area, then draw its outline.
      }
    </p>
  `,
  styles: `
    :host { display: block; }
    .toolbar { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
    .spacer { flex: 1; }
    .map {
      height: 320px;
      border-radius: 12px;
      overflow: hidden;
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .hint { margin: 6px 0 0; color: var(--mat-sys-on-surface-variant); font: var(--mat-sys-body-small); min-height: 1.4em; }
  `,
  host: { '(document:keydown.escape)': 'cancelDraw()' },
})
export class BoundaryEditor {
  readonly value = model<PolygonGeometry | null>(null);
  readonly disabled = input(false);
  /** Word used on the buttons, e.g. "boundary" or "area". */
  readonly noun = input('boundary');

  private readonly mapEl = viewChild.required<ElementRef<HTMLDivElement>>('mapEl');
  protected readonly drawing = signal(false);
  protected readonly areaText = signal('');

  private map?: OlMap;
  private draw?: Draw;
  private readonly source = new VectorSource();

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const map = createBaseMap(this.mapEl().nativeElement);
      map.addLayer(new VectorLayer({ source: this.source, style: areaStyle() }));

      const initial = this.value();
      if (initial) {
        const f = new Feature(fromApiGeometry(initial));
        this.source.addFeature(f);
        this.updateArea(f.getGeometry() as Polygon);
        const extent = this.source.getExtent();
        if (extent) map.getView().fit(extent, { padding: [40, 40, 40, 40], maxZoom: 17 });
      }

      if (!this.disabled()) {
        const modify = new Modify({ source: this.source });
        modify.on('modifyend', (e) => this.emit(e.features.item(0).getGeometry() as Polygon));
        map.addInteraction(modify);
      }

      this.map = map;
      destroyRef.onDestroy(() => map.setTarget(undefined));
    });
  }

  protected startDraw(): void {
    if (!this.map || this.drawing()) return;
    this.draw = new Draw({ source: this.source, type: 'Polygon' });
    this.draw.on('drawstart', () => this.source.clear());
    this.draw.on('drawend', (e) => {
      this.emit(e.feature.getGeometry() as Polygon);
      this.stopDraw();
    });
    this.map.addInteraction(this.draw);
    this.drawing.set(true);
  }

  protected cancelDraw(): void {
    if (!this.drawing()) return;
    this.draw?.abortDrawing();
    this.stopDraw();
    // Restore the existing boundary if the user aborted a redraw.
    const v = this.value();
    if (v && this.source.getFeatures().length === 0) this.source.addFeature(new Feature(fromApiGeometry(v)));
  }

  protected clear(): void {
    this.source.clear();
    this.value.set(null);
    this.areaText.set('');
  }

  protected locate(): void {
    navigator.geolocation?.getCurrentPosition(
      (pos) => this.map?.getView().animate({ center: fromLonLat([pos.coords.longitude, pos.coords.latitude]), zoom: 15 }),
      () => {
        /* permission denied / unavailable: stay where we are */
      },
      { enableHighAccuracy: false, timeout: 10_000 },
    );
  }

  private stopDraw(): void {
    if (this.draw) this.map?.removeInteraction(this.draw);
    this.draw = undefined;
    this.drawing.set(false);
  }

  private emit(geom: Polygon): void {
    this.updateArea(geom);
    this.value.set(toApiGeometry<PolygonGeometry>(geom));
  }

  private updateArea(geom: Polygon): void {
    const m2 = getArea(geom); // geodesic, from the map projection
    this.areaText.set(m2 >= 1_000_000 ? `${(m2 / 1_000_000).toFixed(2)} km²` : `${Math.round(m2).toLocaleString()} m²`);
  }
}
