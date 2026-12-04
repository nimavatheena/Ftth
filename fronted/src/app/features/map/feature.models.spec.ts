import Feature from 'ol/Feature';
import LineString from 'ol/geom/LineString';
import Point from 'ol/geom/Point';
import type { Stroke } from 'ol/style';
import { featureStyle } from './feature-styles';
import { featureLabel, featureType, formatArea, formatLength, layerDef, newFeatureProps, typeLabel } from './feature.models';

describe('feature models', () => {
  it('new features start planned with their type and sensible defaults', () => {
    expect(newFeatureProps({ layer: 'assets', type: 'SPLITTER' })).toMatchObject({
      layer: 'assets',
      assetType: 'SPLITTER',
      status: 'PLANNED',
      splitterRatio: '1:8',
    });
    expect(newFeatureProps({ layer: 'cables', type: 'DROP' })).toMatchObject({ cableType: 'DROP', fiberType: 'G.652D' });
  });

  it('labels combine type and name/code', () => {
    const p = { ...newFeatureProps({ layer: 'assets', type: 'POLE' }), code: 'P-12' };
    expect(featureLabel(p)).toBe('Pole P-12');
    expect(featureType(p)).toBe('POLE');
    expect(typeLabel('zones', 'FAT_ZONE')).toBe('FDB / FAT coverage zone');
    expect(layerDef('ducts').geometry).toBe('LineString');
  });

  it('formats lengths and areas', () => {
    expect(formatLength(8.24)).toBe('8.2 m');
    expect(formatLength(412.4)).toBe('412 m');
    expect(formatLength(1534)).toBe('1.53 km');
    expect(formatArea(2_500_000)).toBe('2.50 km²');
  });
});

describe('feature styles', () => {
  const cable = (status: string) =>
    new Feature({ geometry: new LineString([[0, 0], [1, 1]]), layer: 'cables', cableType: 'FEEDER', status });

  it('status changes the line dash, not the colour', () => {
    const style = featureStyle('cables');
    const stroke = (status: string) => style(cable(status), 1)[1].getStroke() as Stroke;
    expect(stroke('PLANNED').getLineDash()).toEqual([8, 6]);
    expect(stroke('BUILT').getLineDash()).toBeFalsy();
    expect(stroke('PLANNED').getColor()).toBe(stroke('BUILT').getColor());
  });

  it('asset labels only appear when zoomed in', () => {
    const f = new Feature({ geometry: new Point([0, 0]), layer: 'assets', assetType: 'POLE', status: 'BUILT', name: 'P-1' });
    const style = featureStyle('assets');
    expect(style(f, 50).length).toBe(1);
    expect(style(f, 0.5).length).toBe(2);
  });
});
