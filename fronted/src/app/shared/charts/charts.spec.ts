import { TestBed } from '@angular/core/testing';
import { BarList } from './bar-list';
import { LineChart } from './line-chart';
import { SegmentedBar } from './segmented-bar';

describe('BarList', () => {
  const data = [
    { key: 'POLE', label: 'Pole', value: 40 },
    { key: 'SPLITTER', label: 'Splitter', value: 10 },
    { key: 'OLT', label: 'OLT', value: 0 },
  ];

  it('renders one labelled row per datum, longest bar for the max', async () => {
    const f = TestBed.createComponent(BarList);
    f.componentRef.setInput('data', data);
    await f.whenStable();
    const rows = f.nativeElement.querySelectorAll('[role=listitem]') as NodeListOf<HTMLElement>;
    expect(rows.length).toBe(3);
    expect(rows[0].getAttribute('aria-label')).toBe('Pole: 40');
    const ratios = [...f.nativeElement.querySelectorAll('.bar')].map((b) =>
      (b as HTMLElement).style.getPropertyValue('--ratio'),
    );
    expect(ratios).toEqual(['1', '0.25', '0']);
  });

  it('shows a table instead when asked', async () => {
    const f = TestBed.createComponent(BarList);
    f.componentRef.setInput('data', data);
    f.componentRef.setInput('table', true);
    await f.whenStable();
    expect(f.nativeElement.querySelectorAll('tbody tr').length).toBe(3);
    expect(f.nativeElement.querySelector('[role=list]')).toBeNull();
  });
});

describe('SegmentedBar', () => {
  it('shows the empty text when everything is zero', async () => {
    const f = TestBed.createComponent(SegmentedBar);
    f.componentRef.setInput('segments', [{ key: 'a', label: 'A', value: 0, color: 'red' }]);
    f.componentRef.setInput('emptyText', 'No cables');
    await f.whenStable();
    expect(f.nativeElement.textContent).toContain('No cables');
  });

  it('draws only non-zero parts but lists every part in the legend', async () => {
    const f = TestBed.createComponent(SegmentedBar);
    f.componentRef.setInput('segments', [
      { key: 'a', label: 'Feeder', value: 3, color: 'red' },
      { key: 'b', label: 'Distribution', value: 1, color: 'blue' },
      { key: 'c', label: 'Drop', value: 0, color: 'green' },
    ]);
    await f.whenStable();
    expect(f.nativeElement.querySelectorAll('.part').length).toBe(2);
    expect(f.nativeElement.querySelectorAll('.legend li').length).toBe(3);
    expect(f.nativeElement.querySelector('.part').getAttribute('aria-label')).toContain('75%');
  });
});

describe('LineChart', () => {
  it('table view has a row per category and a column per series', async () => {
    const f = TestBed.createComponent(LineChart);
    f.componentRef.setInput('labels', ['W1', 'W2', 'W3']);
    f.componentRef.setInput('series', [
      { key: 'a', label: 'Assigned', color: 'red', values: [1, 2, 3] },
      { key: 'b', label: 'Approved', color: 'blue', values: [0, 1, 2] },
    ]);
    f.componentRef.setInput('table', true);
    await f.whenStable();
    expect(f.nativeElement.querySelectorAll('thead th').length).toBe(3);
    const lastRow = f.nativeElement.querySelectorAll('tbody tr')[2] as HTMLElement;
    expect(lastRow.textContent).toContain('W3');
    expect(lastRow.textContent).toContain('3');
  });
});
