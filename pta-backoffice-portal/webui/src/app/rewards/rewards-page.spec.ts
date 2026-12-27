import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ptaRequestHeader } from '../api';
import { RewardsPage } from './rewards-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

describe('RewardsPage', () => {
  let http: HttpTestingController;
  const base = { client: { id: 'c1', name: 'Alice Martin' }, friend: { id: 'c9', name: 'Gina Guest' }, amount: 1 };
  const rewards = [
    { ...base, id: 'r1', source: 'INVITATION', kind: 'SESSION', earnedAt: '2026-12-03T10:00:00Z', state: 'TO_CHOOSE', chooseBefore: '2027-12-03T10:00:00Z' },
    { ...base, id: 'r2', source: 'GIFT', kind: 'MONTHS', article: 'Yearly', earnedAt: '2026-12-02T10:00:00Z', state: 'GIVEN' },
    { ...base, id: 'r3', source: 'GIFT', kind: 'SESSIONS', amount: 2, article: 'Card 10', earnedAt: '2026-12-01T10:00:00Z', state: 'GIVEN', friend: null }];
  const article = (id: string, profile: string[], more = {}) => ({ id, name: id, profile, onSale: true, clients: true, price: 120, ...more });
  const articles = [article('year', ['SUBSCRIPTION']), article('card', ['PASS'], { quotaMax: 10 }), article('month', ['SUBSCRIPTION']), article('trial', ['PASS', 'TRIAL']),
    article('old', ['PASS'], { onSale: false })];

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  async function render(owner: boolean, list: object[] = rewards) {
    const fixture = TestBed.createComponent(RewardsPage);
    const step = async () => { await settle(); fixture.detectChanges(); };
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'x', staff: true, owner });
    http.expectOne('/api/rewards').flush(list);
    await step();
    if (owner) {
      http.expectOne('/api/reward-settings').flush({ forInvitations: false, forGifts: { year: 1, old: 3 } });
      http.expectOne('/api/articles').flush(articles);
      await step();
    }
    return { step, page: fixture.nativeElement as HTMLElement };
  }

  it('shows the staff who got what, for whom', async () => {
    const { page } = await render(false);
    expect(page.querySelector('[data-settings]')).toBeNull();
    const row = (id: string) => page.querySelector(`[data-reward=${id}]`)!.textContent!;
    expect(row('r1')).toContain('One free session');
    expect(row('r1')).toContain('To be chosen');
    expect(row('r2')).toContain('Yearly: 1 month');
    expect(row('r3')).toContain('Card 10: 2 sessions');
    expect(row('r3')).toContain('no longer a client');
    expect([...page.querySelectorAll('[data-reward=r1] a')].map(a => a.getAttribute('href'))).toEqual(['/customers/c1', '/customers/c9']);
  });

  it('lets the owner set months for subscriptions and sessions for passes', async () => {
    const { step, page } = await render(true, []);
    expect(page.querySelector('.empty')?.textContent).toBe('No reward yet.');
    const amounts = () => [...page.querySelectorAll<HTMLInputElement>('input[type=number]')];
    expect(amounts().map(i => [i.name, i.value, i.max])).toEqual([['year', '1', '12'], ['card', '', '50'], ['month', '', '12']]);
    expect(amounts()[1].closest('label')?.textContent).toContain('card: free sessions');
    const type = (name: string, value: string) => {
      const field = page.querySelector<HTMLInputElement>(`[name=${name}]`)!;
      field.value = value;
      field.dispatchEvent(new Event('input'));
    };
    type('year', '');
    type('card', '2');
    type('month', '0');
    const invitations = page.querySelector<HTMLInputElement>('[name=forInvitations]')!;
    invitations.checked = true;
    invitations.dispatchEvent(new Event('change'));
    await step();
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const call = http.expectOne(r => r.method === 'PUT');
    expect(call.request.body).toEqual({ forInvitations: true, forGifts: { card: 2 } });
    call.flush(call.request.body);
    await step();
    expect(page.querySelector('[role=status]')?.textContent).toBe('Saved.');
    expect(amounts().map(i => i.value)).toEqual(['', '2', '']);
  });
});
