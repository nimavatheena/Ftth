import { enumLabel, formatCount, formatKm, timeAgo } from './format';

describe('format helpers', () => {
  it('formatCount is full below 10,000 and compact above', () => {
    expect(formatCount(1284)).toBe(new Intl.NumberFormat().format(1284));
    expect(formatCount(12_900)).toMatch(/12\.9\s?K/i);
  });

  it('formatKm picks precision by magnitude', () => {
    expect(formatKm(0)).toBe('0 km');
    expect(formatKm(0.4234)).toMatch(/^0[.,]42 km$/);
    expect(formatKm(12.34)).toMatch(/^12[.,]3 km$/);
  });

  it('timeAgo describes relative time', () => {
    const now = Date.parse('2026-01-10T12:00:00Z');
    expect(timeAgo('2026-01-10T11:59:50Z', now)).toBe('just now');
    expect(timeAgo('2026-01-10T11:57:00Z', now)).toMatch(/3 minutes ago/);
    expect(timeAgo('2026-01-09T12:00:00Z', now)).toMatch(/yesterday|1 day ago/);
  });

  it('enumLabel humanises API enums', () => {
    expect(enumLabel('IN_PROGRESS')).toBe('In progress');
    expect(enumLabel('OLT')).toBe('Olt');
  });
});
