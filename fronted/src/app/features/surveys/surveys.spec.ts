import { TestBed } from '@angular/core/testing';
import { formatBytes } from '../../shared/image';
import { PendingPoint, PointOutbox } from './capture/point-outbox';
import { surveyMarkerSvg } from './survey-marker';
import { optionLabel, POLE_CONDITIONS, SURVEY_STATUS_STYLE } from './survey.models';

const pending = (pointId: string, surveyId = 's1'): PendingPoint => ({
  surveyId,
  pointId,
  geometry: { type: 'Point', coordinates: [8.5, 47.3] },
  properties: {
    gpsAccuracyM: 4,
    capturedAt: '2026-01-01T00:00:00Z',
    poleCondition: 'GOOD',
    ductAvailability: null,
    obstruction: null,
    buildingType: null,
    homesCount: null,
    remarks: null,
  },
  queuedAt: 1,
});

describe('PointOutbox', () => {
  beforeEach(() => localStorage.clear());

  it('persists queued points across instances and replaces by point id', () => {
    const a = TestBed.inject(PointOutbox);
    a.put(pending('p1'));
    a.put(pending('p2'));
    a.put({ ...pending('p1'), queuedAt: 2 }); // retry of the same capture
    expect(a.items().length).toBe(2);

    TestBed.resetTestingModule();
    const b = TestBed.inject(PointOutbox);
    expect(b.items().map((p) => p.pointId).sort()).toEqual(['p1', 'p2']);
    expect(b.forSurvey('s1').length).toBe(2);
    expect(b.forSurvey('other').length).toBe(0);
  });

  it('removes sent points', () => {
    const o = TestBed.inject(PointOutbox);
    o.put(pending('p1'));
    o.remove('p1');
    expect(o.items()).toEqual([]);
    expect(JSON.parse(localStorage.getItem('ftth.survey.outbox')!)).toEqual([]);
  });

  it('survives corrupt storage', () => {
    localStorage.setItem('ftth.survey.outbox', '{not json');
    expect(TestBed.inject(PointOutbox).items()).toEqual([]);
  });
});

describe('survey presentation', () => {
  it('every status has an icon, a label and a distinct marker glyph', () => {
    const svgs = Object.keys(SURVEY_STATUS_STYLE).map((s) => surveyMarkerSvg(s as never));
    expect(new Set(svgs).size).toBe(5);
    for (const style of Object.values(SURVEY_STATUS_STYLE)) {
      expect(style.icon).toBeTruthy();
      expect(style.label).toBeTruthy();
    }
  });

  it('labels enum values', () => {
    expect(optionLabel(POLE_CONDITIONS, 'NO_POLE')).toBe('No pole');
    expect(optionLabel(POLE_CONDITIONS, null)).toBe('—');
    expect(formatBytes(2_500_000)).toBe('2.4 MB');
  });
});
