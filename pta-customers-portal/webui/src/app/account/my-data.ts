import { HttpClient } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { lang, t } from '../i18n/i18n';

/** The client takes away all that the business holds about them, open account or closed. */
@Component({
  selector: 'pta-my-data',
  styleUrl: './account.scss',
  host: { 'data-my-data': '' },
  template: `
    <section class="panel" aria-labelledby="my-data-title">
      <h2 id="my-data-title">{{ t('myData.title') }}</h2>
      <p class="note">{{ t(when() === 'closing' ? 'myData.beforeClosing' : when() === 'closed' ? 'myData.onceClosed' : 'myData.lead') }}</p>
      <p class="buttons">
        <button type="button" class="action" [disabled]="state() === 'busy'" (click)="download()">{{ t(state() === 'busy' ? 'myData.preparing' : 'myData.download') }}</button>
      </p>
      @switch (state()) {
        @case ('failed') { <p class="problem" role="alert">{{ t('myData.failed') }}</p> }
        @case ('done') { <p class="note" role="status">{{ t('myData.done') }}</p> }
      }
    </section>
  `,
})
export class MyData {
  private readonly http = inject(HttpClient);
  protected readonly t = t;
  /** What is said of it: before closing the account, its health answers go with it; once closed, they are gone. */
  readonly when = input<'open' | 'closing' | 'closed'>('open');
  protected readonly state = signal<'idle' | 'busy' | 'done' | 'failed'>('idle');

  protected async download() {
    this.state.set('busy');
    try {
      // asked here rather than by a link: a refusal is said on the page, not saved as the file
      const { body, headers } = await firstValueFrom(this.http.get('/api/me/export', {
        params: { lang: lang() }, headers: { 'X-PTA-Request': '1' }, responseType: 'blob', observe: 'response',
      }));
      const url = URL.createObjectURL(body!);
      const link = document.createElement('a');
      link.href = url;
      link.download = /filename="([^"]+)"/.exec(headers.get('Content-Disposition') ?? '')?.[1] ?? 'my-data.zip';
      link.click();
      // some browsers read it a little later
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
      this.state.set('done');
    } catch {
      this.state.set('failed');
    }
  }
}
