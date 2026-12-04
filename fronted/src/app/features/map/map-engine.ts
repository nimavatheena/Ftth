import Feature from 'ol/Feature';
import type OlMap from 'ol/Map';
import type { EventsKey } from 'ol/events';
import { click } from 'ol/events/condition';
import type Geometry from 'ol/geom/Geometry';
import type LineString from 'ol/geom/LineString';
import type Polygon from 'ol/geom/Polygon';
import { DoubleClickZoom, Draw, Modify, Select, Snap, Translate } from 'ol/interaction';
import TileLayer from 'ol/layer/Tile';
import VectorLayer from 'ol/layer/Vector';
import { bbox as bboxStrategy } from 'ol/loadingstrategy';
import { unByKey } from 'ol/Observable';
import Point from 'ol/geom/Point';
import { fromLonLat, toLonLat, transformExtent } from 'ol/proj';
import { Circle, Stroke, Style } from 'ol/style';
import VectorSource from 'ol/source/Vector';
import XYZ from 'ol/source/XYZ';
import { getArea, getLength } from 'ol/sphere';
import { BBox, PolygonGeometry } from '../../core/geo/geojson';
import { createBaseMap, fromApiGeometry, geoJsonFormat } from '../../shared/map/map-utils';
import { boundaryStyle, featureStyle, measureStyle, selectedStyle } from './feature-styles';
import { surveyPointStyle } from '../surveys/survey-marker';
import type { SurveyStatus } from '../surveys/survey.models';
import {
  ApiFeature,
  DrawTool,
  FeatureCollectionResponse,
  formatArea,
  formatLength,
  LayerId,
  LAYERS,
  layerDef,
  newFeatureProps,
} from './feature.models';

export type BaseLayer = 'osm' | 'satellite';

export interface SatelliteConfig {
  url: string;
  attributions: string;
  maxZoom: number;
}

export interface MapEngineOptions {
  canEdit: boolean;
  satellite: SatelliteConfig;
  load(layer: LayerId, bbox: BBox): Promise<FeatureCollectionResponse>;
  /** False while the selected feature has unsaved changes: clicks then don't change the selection. */
  allowSelectionChange(): boolean;
  onSelect(feature: Feature | null): void;
  onDrawEnd(feature: Feature): void;
  onGeometryEdited(feature: Feature): void;
  onPointer(lonLat: [number, number] | null): void;
  onMeasure(text: string | null): void;
  onLoadError(): void;
  /** Read-only overlay of survey points (optional). */
  loadSurveyPoints?(bbox: BBox): Promise<FeatureCollectionResponse>;
  onSurveyPointClick?(properties: Record<string, unknown> | null): void;
}

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));

const ring = (color: string) => [
  new Style({ image: new Circle({ radius: 16, stroke: new Stroke({ color: '#ffffff', width: 6 }) }) }),
  new Style({ image: new Circle({ radius: 16, stroke: new Stroke({ color, width: 3 }) }) }),
];
const ANALYSIS_ERROR = ring('#dc3c3d');
const ANALYSIS_WARNING = ring('#d28e05');

/** Geodesic length/area of a geometry in the map projection, formatted. */
export function measureText(geom: Geometry): string {
  if (geom.getType() === 'Polygon') {
    const ring = (geom as Polygon).getLinearRing(0)!;
    return `${formatArea(getArea(geom))} · perimeter ${formatLength(getLength(ring))}`;
  }
  return formatLength(getLength(geom as LineString));
}

/**
 * Owns the OpenLayers map: base layers, one bbox-loaded vector layer per network layer,
 * and the select / modify / translate / draw / snap / measure interactions.
 * UI state lives in the Angular component; this class reports events through callbacks.
 */
export class MapEngine {
  readonly map: OlMap;
  private readonly sources = {} as Record<LayerId, VectorSource>;
  private readonly vectorLayers = {} as Record<LayerId, VectorLayer>;
  private readonly locked = new Set<LayerId>();
  private readonly osm: TileLayer;
  private readonly satellite: TileLayer;
  private readonly boundarySource = new VectorSource();
  private readonly measureSource = new VectorSource();
  private readonly analysisSource = new VectorSource();
  private readonly select: Select;
  private readonly modify?: Modify;
  private readonly translate?: Translate;
  private draw?: Draw;
  private measure?: Draw;
  private snaps: Snap[] = [];
  private measureKey?: EventsKey;
  private sketching = false;
  private surveyLayer?: VectorLayer;

  constructor(target: HTMLElement, private readonly opts: MapEngineOptions) {
    this.map = createBaseMap(target);
    this.osm = this.map.getLayers().item(0) as TileLayer;
    this.satellite = new TileLayer({
      visible: false,
      source: new XYZ({ url: opts.satellite.url, attributions: opts.satellite.attributions, maxZoom: opts.satellite.maxZoom }),
    });
    this.map.addLayer(this.satellite);
    this.map.addLayer(new VectorLayer({ source: this.boundarySource, style: boundaryStyle }));

    for (const def of LAYERS) {
      const source: VectorSource = new VectorSource({
        strategy: bboxStrategy,
        loader: (extent, _resolution, projection, success, failure) => {
          const ll = transformExtent(extent, projection, 'EPSG:4326');
          const bbox: BBox = [clamp(ll[0], -180, 180), clamp(ll[1], -90, 90), clamp(ll[2], -180, 180), clamp(ll[3], -90, 90)];
          if (bbox[0] >= bbox[2] || bbox[1] >= bbox[3]) {
            success?.([]);
            return;
          }
          opts
            .load(def.id, bbox)
            .then((res) => {
              const features = res.features.map((f) => this.readFeature(f));
              source.addFeatures(features); // features already present (same id) are skipped
              // Too many to send at once: forget this extent so zooming in loads the rest.
              if (res.truncated) source.removeLoadedExtent(extent);
              success?.(features);
            })
            .catch(() => {
              source.removeLoadedExtent(extent);
              failure?.();
              opts.onLoadError();
            });
        },
      });
      const layer = new VectorLayer({ source, style: featureStyle(def.id), properties: { layerId: def.id } });
      this.sources[def.id] = source;
      this.vectorLayers[def.id] = layer;
      this.map.addLayer(layer);
    }
    if (opts.loadSurveyPoints) {
      const load = opts.loadSurveyPoints;
      const surveySource: VectorSource = new VectorSource({
        strategy: bboxStrategy,
        loader: (extent, _r, projection, success, failure) => {
          const ll = transformExtent(extent, projection, 'EPSG:4326');
          const bbox: BBox = [clamp(ll[0], -180, 180), clamp(ll[1], -90, 90), clamp(ll[2], -180, 180), clamp(ll[3], -90, 90)];
          if (bbox[0] >= bbox[2] || bbox[1] >= bbox[3]) {
            success?.([]);
            return;
          }
          load(bbox)
            .then((res) => {
              const features = res.features.map((f) => this.readFeature(f));
              surveySource.addFeatures(features);
              if (res.truncated) surveySource.removeLoadedExtent(extent);
              success?.(features);
            })
            .catch(() => {
              surveySource.removeLoadedExtent(extent);
              failure?.();
            });
        },
      });
      this.surveyLayer = new VectorLayer({
        source: surveySource,
        style: (f) => surveyPointStyle(f.get('surveyStatus') as SurveyStatus),
      });
      this.map.addLayer(this.surveyLayer);
      this.map.on('singleclick', (e) => {
        if (!this.select.getActive() || !this.surveyLayer?.getVisible()) return;
        const hit = this.map.forEachFeatureAtPixel(e.pixel, (f) => f, {
          layerFilter: (l) => l === this.surveyLayer,
          hitTolerance: 6,
        });
        opts.onSurveyPointClick?.(hit ? hit.getProperties() : null);
      });
    }
    this.map.addLayer(new VectorLayer({ source: this.measureSource, style: measureStyle }));
    this.map.addLayer(
      new VectorLayer({
        source: this.analysisSource,
        style: (f) => (f.get('severity') === 'ERROR' ? ANALYSIS_ERROR : ANALYSIS_WARNING),
      }),
    );

    this.select = new Select({
      layers: (l) => this.isSelectable(l.get('layerId') as LayerId | undefined),
      style: selectedStyle,
      condition: (e) => click(e) && opts.allowSelectionChange(),
      hitTolerance: 6,
    });
    this.select.on('select', () => opts.onSelect(this.selected()));
    this.map.addInteraction(this.select);

    if (opts.canEdit) {
      this.modify = new Modify({ features: this.select.getFeatures(), pixelTolerance: 10 });
      this.modify.on('modifyend', (e) => opts.onGeometryEdited(e.features.item(0) as Feature));
      this.translate = new Translate({ features: this.select.getFeatures() });
      this.translate.setActive(false);
      this.translate.on('translateend', (e) => opts.onGeometryEdited(e.features.item(0) as Feature));
      this.map.addInteraction(this.modify);
      this.map.addInteraction(this.translate);
      this.refreshSnaps();
    }

    this.map.on('pointermove', (e) => {
      if (e.dragging) return;
      opts.onPointer(toLonLat(e.coordinate) as [number, number]);
      const hit = this.map.hasFeatureAtPixel(e.pixel, {
        layerFilter: (l) => this.isSelectable(l.get('layerId') as LayerId | undefined),
        hitTolerance: 6,
      });
      const el = this.map.getTargetElement();
      if (el) el.style.cursor = hit && this.select.getActive() ? 'pointer' : '';
    });
    this.map.getViewport()?.addEventListener('mouseleave', () => opts.onPointer(null));
  }

  // ------------------------------------------------------------------ layers

  setBaseLayer(base: BaseLayer): void {
    this.osm.setVisible(base === 'osm');
    this.satellite.setVisible(base === 'satellite');
  }

  setLayerState(id: LayerId, state: { visible: boolean; opacity: number; locked: boolean }): void {
    const layer = this.vectorLayers[id];
    layer.setVisible(state.visible);
    layer.setOpacity(state.opacity);
    if (state.locked) this.locked.add(id);
    else this.locked.delete(id);
  }

  setSurveyPointsVisible(visible: boolean): void {
    this.surveyLayer?.setVisible(visible);
  }

  setBoundary(boundary: PolygonGeometry | null): void {
    this.boundarySource.clear();
    if (boundary) this.boundarySource.addFeature(new Feature(fromApiGeometry(boundary)));
  }

  fitBBox(bbox: BBox, maxZoom = 18): void {
    const extent = transformExtent(bbox, 'EPSG:4326', 'EPSG:3857');
    this.map.getView().fit(extent, { padding: [60, 60, 60, 60], maxZoom, duration: 300 });
  }

  // ------------------------------------------------------------------ selection

  selected(): Feature | null {
    return (this.select.getFeatures().item(0) as Feature | undefined) ?? null;
  }

  /** Programmatic selection (doesn't fire onSelect). */
  setSelected(feature: Feature | null): void {
    const features = this.select.getFeatures();
    features.clear();
    if (feature) features.push(feature);
  }

  find(layer: LayerId, id: string): Feature | null {
    return (this.sources[layer].getFeatureById(id) as Feature | null) ?? null;
  }

  /** Selects a feature once its layer has loaded it (after a fit to a search result). */
  selectWhenLoaded(layer: LayerId, id: string, done: (f: Feature) => void): void {
    const found = this.find(layer, id);
    if (found) {
      done(found);
      return;
    }
    let tries = 0;
    const key = this.sources[layer].on('featuresloadend', () => {
      const f = this.find(layer, id);
      if (f || ++tries > 8) unByKey(key);
      if (f) done(f);
    });
  }

  setMoveMode(on: boolean): void {
    this.translate?.setActive(on);
    this.modify?.setActive(!on);
  }

  // ------------------------------------------------------------------ feature updates

  /** Applies the server's version of a feature (after create/update) to the map feature. */
  applyApiFeature(feature: Feature, api: ApiFeature): void {
    feature.setId(api.id);
    feature.setGeometry(fromApiGeometry(api.geometry));
    feature.setProperties(api.properties);
  }

  /** Adds a feature the server just created (e.g. a drop cable made from the attribute form). */
  addApiFeature(api: ApiFeature): Feature {
    const f = this.readFeature(api);
    this.sources[api.properties.layer].addFeature(f);
    return f;
  }

  /** Reloads every layer from the server (after an import). Unsaved edits must be resolved first. */
  reloadAll(): void {
    this.setSelected(null);
    LAYERS.forEach((def) => this.sources[def.id].refresh());
    this.surveyLayer?.getSource()?.refresh();
  }

  /**
   * Analysis results as rings around the affected places (error red, warning amber, white halo
   * for contrast on any base map). The side panel lists the same items with icons and text.
   */
  setAnalysisMarkers(markers: { lon: number; lat: number; severity: 'ERROR' | 'WARNING' }[]): void {
    this.analysisSource.clear();
    for (const m of markers) {
      const f = new Feature(new Point(fromLonLat([m.lon, m.lat])));
      f.set('severity', m.severity);
      this.analysisSource.addFeature(f);
    }
  }

  remove(feature: Feature): void {
    const layer = feature.get('layer') as LayerId;
    const source = this.sources[layer];
    if (source.hasFeature(feature)) source.removeFeature(feature);
    if (this.selected() === feature) this.setSelected(null);
  }

  // ------------------------------------------------------------------ drawing

  /** Arms a draw tool. After each sketch it pauses until {@link resumeDraw} (i.e. the attributes are saved). */
  startDraw(tool: DrawTool): void {
    this.stopDraw();
    this.stopMeasure();
    const draw = new Draw({ source: this.sources[tool.layer], type: layerDef(tool.layer).geometry });
    draw.on('drawstart', () => (this.sketching = true));
    draw.on('drawabort', () => (this.sketching = false));
    draw.on('drawend', (e) => {
      this.sketching = false;
      e.feature.setProperties(newFeatureProps(tool));
      draw.setActive(false);
      this.setSelected(e.feature);
      this.opts.onDrawEnd(e.feature);
    });
    this.draw = draw;
    this.select.setActive(false);
    this.map.addInteraction(draw);
    this.refreshSnaps();
    this.updateDoubleClickZoom();
  }

  resumeDraw(): void {
    this.draw?.setActive(true);
  }

  isDrawing(): boolean {
    return !!this.draw;
  }

  /** Discards the sketch in progress (Esc). Returns false if there was none. */
  abortSketch(): boolean {
    if (!this.draw || !this.sketching) return false;
    this.draw.abortDrawing();
    this.sketching = false;
    return true;
  }

  removeLastPoint(): void {
    this.draw?.removeLastPoint();
  }

  stopDraw(): void {
    if (this.draw) {
      this.draw.abortDrawing();
      this.map.removeInteraction(this.draw);
      this.draw = undefined;
      this.sketching = false;
    }
    this.select.setActive(!this.measure);
    this.updateDoubleClickZoom();
  }

  // ------------------------------------------------------------------ measuring

  startMeasure(kind: 'length' | 'area'): void {
    this.stopDraw();
    this.stopMeasure();
    const m = new Draw({ source: this.measureSource, type: kind === 'length' ? 'LineString' : 'Polygon', style: measureStyle });
    m.on('drawstart', (e) => {
      this.measureSource.clear();
      const geom = e.feature.getGeometry()!;
      if (this.measureKey) unByKey(this.measureKey);
      this.measureKey = geom.on('change', () => this.opts.onMeasure(measureText(geom)));
    });
    m.on('drawend', (e) => {
      if (this.measureKey) unByKey(this.measureKey);
      this.opts.onMeasure(measureText(e.feature.getGeometry()!));
    });
    this.measure = m;
    this.select.setActive(false);
    this.map.addInteraction(m);
    this.refreshSnaps();
    this.updateDoubleClickZoom();
    this.opts.onMeasure(null);
  }

  stopMeasure(): void {
    if (this.measure) {
      this.map.removeInteraction(this.measure);
      this.measure = undefined;
    }
    if (this.measureKey) unByKey(this.measureKey);
    this.measureSource.clear();
    this.opts.onMeasure(null);
    this.select.setActive(!this.draw);
    this.updateDoubleClickZoom();
  }

  // ------------------------------------------------------------------ misc

  /** Double-click finishes a sketch; it must not also zoom the map while a draw/measure tool is armed. */
  private updateDoubleClickZoom(): void {
    const dcz = this.map
      .getInteractions()
      .getArray()
      .find((i) => i instanceof DoubleClickZoom);
    dcz?.setActive(!this.draw && !this.measure);
  }

  toApiGeometry(feature: Feature) {
    return geoJsonFormat.writeGeometryObject(feature.getGeometry()!, { decimals: 7 });
  }

  dispose(): void {
    this.map.setTarget(undefined);
  }

  private readFeature(api: ApiFeature): Feature {
    return geoJsonFormat.readFeature(api) as Feature;
  }

  private isSelectable(id: LayerId | undefined): boolean {
    return !!id && !this.locked.has(id) && this.vectorLayers[id].getVisible();
  }

  /** Snap must be added after the interactions it serves, so it's re-added whenever those change. */
  private refreshSnaps(): void {
    this.snaps.forEach((s) => this.map.removeInteraction(s));
    this.snaps = LAYERS.map((def) => new Snap({ source: this.sources[def.id], pixelTolerance: 12 }));
    this.snaps.forEach((s) => this.map.addInteraction(s));
  }
}
