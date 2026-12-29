import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { configure } from '../i18n/i18n';
import { TeamPage } from './team-page';

const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };
const MARCO = { id: 'm', name: 'Marco', address: 'marco@example.ch', coach: true, staff: true, owner: false, waiting: false, unfinished: false };

describe('TeamPage', () => {
  async function open(owner = true) {
    configure(null, 'en');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(TeamPage);
    const show = async () => { await settle(); fixture.detectChanges(); await settle(); };
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ name: 'x', staff: true, owner });
    await show();
    const page = fixture.nativeElement as HTMLElement;
    const button = (name: string) => [...page.querySelectorAll('button')].find(b => b.textContent!.trim() === name)!;
    return { http, show, page, button };
  }
  const listed = (http: HttpTestingController, members: object[]) => http.expectOne('/api/team').flush({ members, withoutAccess: [] });
  afterEach(() => vi.restoreAllMocks());

  it('asks nothing for who is not the owner', async () => {
    const { http, page } = await open(false);
    http.expectNone('/api/team');
    expect(page.querySelector('[data-add]')).toBeNull();
  });

  it('warns before a coach stops coaching, and changes nothing without a yes', async () => {
    const { http, show, page, button } = await open();
    listed(http, [MARCO]);
    await show();
    const asked = vi.spyOn(window, 'confirm').mockReturnValue(false);
    button('Change roles').click();
    await show();
    page.querySelector<HTMLInputElement>('[data-team] input[name=coach]')!.click();
    button('Save').click();
    http.expectOne('/api/team/m/departure').flush({ sessions: 1 });
    await show();
    expect(asked.mock.calls[0][0]).toContain('1 coming session will need another instructor.');
    http.expectNone('/api/team/m');
  });

  it('says that access to the back office ends within 15 minutes', async () => {
    const { http, show, page, button } = await open();
    listed(http, [{ ...MARCO, coach: false }]);
    await show();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    button('Remove').click();
    await show();
    http.expectOne('/api/team/m').flush({ sessions: 0 });
    await show();
    listed(http, []);
    await show();
    expect(page.querySelector('[role=status]')?.textContent).toContain('15 minutes');
  });

  it('reads the team again after a failure: something may have changed', async () => {
    const { http, show, page, button } = await open();
    listed(http, []);
    await show();
    button('Add to the team').click();
    http.expectOne(r => r.method === 'POST').flush({ code: 'NotFinished' }, { status: 502, statusText: 'Bad Gateway' });
    await show();
    listed(http, [{ ...MARCO, unfinished: true }]);
    await show();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('nothing is done twice');
    expect(page.querySelector('[data-team]')?.textContent).toContain('Not finished');
  });
});
