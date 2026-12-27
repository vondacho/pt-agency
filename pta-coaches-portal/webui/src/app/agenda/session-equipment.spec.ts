import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { SessionEquipmentPanel } from './session-equipment';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('SessionEquipmentPanel', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(answer: object) {
    const fixture = TestBed.createComponent(SessionEquipmentPanel);
    fixture.componentRef.setInput('session', 's1');
    fixture.componentRef.setInput('business', 'luisa');
    const step = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    http.expectOne('/api/agenda/sessions/s1/equipment?business=luisa').flush(answer);
    await step();
    return { step, page: fixture.nativeElement as HTMLElement };
  }

  it('says what the session needs, and sends what is damaged to the staff', async () => {
    const { step, page } = await render({ needed: [{ id: 'e2', name: 'Mats', quantity: 12 }], kinds: [{ id: 'e1', name: 'Bands' }, { id: 'e2', name: 'Mats' }] });
    expect(page.querySelector('li')?.textContent).toBe('Mats: 12');
    page.querySelector('button')!.click();
    await step();
    const type = (name: string, value: string) => {
      const field = page.querySelector<HTMLInputElement>(`[name=${name}]`)!;
      field.value = value;
      field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input'));
    };
    const submit = async () => { page.querySelector('form')!.dispatchEvent(new Event('submit')); await step(); };
    type('quantity', '0');
    await submit();
    expect(page.querySelector('[role=alert]')?.textContent).toBe('Enter a whole number.');
    type('quantity', '2');
    type('problem', 'MISSING');
    type('note', ' Gone ');
    await submit();
    const call = http.expectOne('/api/agenda/sessions/s1/equipment-reports?business=luisa');
    expect(call.request.body).toEqual({ equipment: 'e2', problem: 'MISSING', quantity: 2, note: 'Gone' });
    call.flush({ id: 'r' });
    await step();
    expect(page.querySelector('[role=status]')?.textContent).toContain('Thank you');
    expect(page.querySelector('form')).toBeNull();
  });

  it('shows nothing for a business without equipment', async () => {
    const { page } = await render({ needed: [], kinds: [] });
    expect(page.textContent?.trim()).toBe('');
  });
});
