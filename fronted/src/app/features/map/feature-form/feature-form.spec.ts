import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FeatureProps, newFeatureProps } from '../feature.models';
import { FeatureForm } from './feature-form';

describe('FeatureForm', () => {
  let fixture: ComponentFixture<FeatureForm>;
  let el: HTMLElement;
  let saved: FeatureProps | null;

  async function render(props: FeatureProps, opts: { isNew?: boolean; canEdit?: boolean } = {}): Promise<void> {
    fixture = TestBed.createComponent(FeatureForm);
    fixture.componentRef.setInput('props', props);
    fixture.componentRef.setInput('isNew', opts.isNew ?? true);
    fixture.componentRef.setInput('canEdit', opts.canEdit ?? true);
    saved = null;
    fixture.componentInstance.save.subscribe((p) => (saved = p));
    el = fixture.nativeElement;
    await fixture.whenStable();
  }

  function type(name: string, value: string): void {
    const input = el.querySelector<HTMLInputElement>(`[formcontrolname=${name}]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function submit(): void {
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
  }

  it('shows splitter fields only for splitters', async () => {
    await render(newFeatureProps({ layer: 'assets', type: 'SPLITTER' }));
    expect(el.textContent).toContain('Splitter ratio');
    await render(newFeatureProps({ layer: 'assets', type: 'POLE' }));
    expect(el.textContent).not.toContain('Splitter ratio');
    expect(el.textContent).not.toContain('Homes / units');
  });

  it('emits a payload with only the fields relevant to the layer', async () => {
    await render(newFeatureProps({ layer: 'cables', type: 'FEEDER' }));
    type('name', '  Ring A  ');
    type('slackM', '25');
    submit();
    expect(saved).toMatchObject({
      layer: 'cables',
      cableType: 'FEEDER',
      name: 'Ring A',
      code: null,
      status: 'PLANNED',
      fiberType: 'G.652D',
      slackM: 25,
    });
    expect(saved).not.toHaveProperty('capacity');
  });

  it('sends the loaded version on update', async () => {
    await render({ ...newFeatureProps({ layer: 'zones', type: 'SERVICE_AREA' }), version: 7, areaM2: 12500 }, { isNew: false });
    expect(el.textContent).toContain('12,500 m²');
    type('name', 'North');
    submit();
    expect(saved?.version).toBe(7);
  });

  it('is read-only without edit rights', async () => {
    await render({ ...newFeatureProps({ layer: 'assets', type: 'POLE' }), version: 1 }, { isNew: false, canEdit: false });
    expect(el.querySelector<HTMLInputElement>('[formcontrolname=name]')!.disabled).toBe(true);
    expect(el.textContent).toContain('Read-only');
    expect(el.querySelector('button[type=submit]')).toBeNull();
  });

  it('shows server field errors under the field', async () => {
    await render(newFeatureProps({ layer: 'assets', type: 'OLT' }));
    fixture.componentRef.setInput('fieldErrors', { capacity: 'must be greater than 0' });
    await fixture.whenStable();
    const errors = [...el.querySelectorAll('mat-error')].map((e) => e.textContent?.trim());
    expect(errors).toContain('must be greater than 0');
  });
});
