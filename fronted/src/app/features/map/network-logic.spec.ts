import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { AnalysisPanel } from './analysis-panel/analysis-panel';
import { ImportDialog } from './import-dialog/import-dialog';
import { AnalysisResult, DEFAULT_LOSS_SETTINGS, ImportReport } from './network-logic.models';
import { fileNameFrom } from './network.service';

describe('fileNameFrom', () => {
  it('reads plain and RFC 5987 file names', () => {
    expect(fileNameFrom('attachment; filename="zurich-west.kml"')).toBe('zurich-west.kml');
    expect(fileNameFrom("attachment; filename*=UTF-8''z%C3%BCrich.geojson")).toBe('zürich.geojson');
    expect(fileNameFrom(null)).toBeNull();
  });
});

const RESULT: AnalysisResult = {
  settings: DEFAULT_LOSS_SETTINGS,
  summary: { customers: 3, connected: 2, pass: 1, marginal: 0, fail: 1, worstLossDb: 29.4, errors: 2, warnings: 0 },
  customers: [
    {
      assetId: 'c1', label: 'Far home', homes: 1, oltId: 'o', pathLengthM: 18500, cableCount: 2,
      splitters: [{ id: 's', label: 'SP', ratio: '1:64' }], totalSplit: '1:64',
      loss: { fiberLossDb: 6.48, splitterLossDb: 20.5, connectorLossDb: 1.2, spliceLossDb: 0.3, totalDb: 29.4, headroomDb: -1.4, status: 'FAIL' },
      lon: 8.5, lat: 47.3,
    },
  ],
  issues: [
    { severity: 'ERROR', code: 'LOSS_BUDGET_EXCEEDED', message: 'Far home: 29.4 dB exceeds the 28 dB budget.', layer: 'assets', featureId: 'c1', lon: 8.5, lat: 47.3 },
    { severity: 'ERROR', code: 'CUSTOMER_UNREACHABLE', message: 'Orphan has no fiber path to an OLT.', layer: 'assets', featureId: 'c2', lon: 8.6, lat: 47.3 },
  ],
};

describe('AnalysisPanel', () => {
  it('shows the summary and lets an issue be located', async () => {
    const f = TestBed.createComponent(AnalysisPanel);
    f.componentRef.setInput('settings', DEFAULT_LOSS_SETTINGS);
    f.componentRef.setInput('result', RESULT);
    const located: string[] = [];
    f.componentInstance.locate.subscribe((e) => located.push(e.id!));
    await f.whenStable();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Worst path: 29.4 dB of 28 dB');
    expect(el.textContent).toContain('Issues (2)');
    (el.querySelector('.issues button') as HTMLButtonElement).click();
    expect(located).toEqual(['c1']);
  });

  it('emits the chosen budget class when re-run', async () => {
    const f = TestBed.createComponent(AnalysisPanel);
    f.componentRef.setInput('settings', DEFAULT_LOSS_SETTINGS);
    let ran: number | null = null;
    f.componentInstance.run.subscribe((s) => (ran = s.budgetDb));
    await f.whenStable();
    (f.componentInstance as unknown as { budgetDb: number }).budgetDb = 32;
    (f.nativeElement as HTMLElement).querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(ran).toBe(32);
  });
});

describe('ImportDialog', () => {
  const report = (over: Partial<ImportReport>): ImportReport => ({
    format: 'GEOJSON', featuresRead: 3, byLayer: { assets: 2, cables: 1, ducts: 0, zones: 0 },
    errors: [], errorCount: 0, dryRun: true, imported: false, ...over,
  });

  it('checks first, then imports and closes', async () => {
    const close = vi.fn();
    TestBed.configureTestingModule({
      imports: [ImportDialog],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: { projectId: 'p1' } },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    const f = TestBed.createComponent(ImportDialog);
    const http = TestBed.inject(HttpTestingController);
    await f.whenStable();
    const el = f.nativeElement as HTMLElement;

    const input = el.querySelector('input[type=file]') as HTMLInputElement;
    const file = new File(['{"type":"FeatureCollection","features":[]}'], 'net.geojson', { type: 'application/json' });
    Object.defineProperty(input, 'files', { value: [file], configurable: true });
    input.dispatchEvent(new Event('change'));
    await f.whenStable();

    const buttonText = (t: string) => [...el.querySelectorAll('button')].find((b) => b.textContent!.includes(t)) as HTMLButtonElement;
    buttonText('Check file').click();
    const check = http.expectOne((r) => r.url === '/api/v1/projects/p1/import');
    expect(check.request.params.get('dryRun')).toBe('true');
    check.flush(report({}));
    await f.whenStable();
    expect(el.textContent).toContain('Ready to import 3 features');

    buttonText('Import 3 features').click();
    const real = http.expectOne((r) => r.url === '/api/v1/projects/p1/import');
    expect(real.request.params.get('dryRun')).toBe('false');
    real.flush(report({ dryRun: false, imported: true }));
    expect(close).toHaveBeenCalledWith(true);
    http.verify();
  });

  it('lists errors and offers no import', async () => {
    TestBed.configureTestingModule({
      imports: [ImportDialog],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: { projectId: 'p1' } },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
      ],
    });
    const f = TestBed.createComponent(ImportDialog);
    const http = TestBed.inject(HttpTestingController);
    (f.componentInstance as unknown as { file: { set(v: File): void } }).file.set(new File(['x'], 'a.kml'));
    (f.componentInstance as unknown as { check(): void }).check();
    http.expectOne(() => true).flush(report({ errorCount: 1, errors: [{ index: 2, name: 'P2', message: "Invalid value for 'assetType'" }] }));
    await f.whenStable();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('#2 P2');
    expect(el.textContent).not.toContain('Import 3 features');
  });
});
