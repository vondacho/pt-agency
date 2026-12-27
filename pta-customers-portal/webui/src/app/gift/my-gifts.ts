import { httpResource } from '@angular/common/http';
import { afterRenderEffect, Component, computed, ElementRef, inject, input, signal } from '@angular/core';

import { t } from '../i18n/i18n';
import { shortDate } from '../me/my-space.model';
import { OfferedGift, OffersService, refusal } from './offers.service';

/** How many of theirs are listed; every one to pay is. */
const LISTED = 10;

/** In the participant's space: the gifts they offered, once there are any. What became of each, not who used it. */
@Component({
  selector: 'pta-my-gifts',
  template: `
    @if (listed().length) {
      <section class="gifts" aria-labelledby="gifts-title">
        <h2 id="gifts-title">{{ t('offer.mine') }}</h2>
        @if (done(); as said) { <p class="done" role="status">{{ said }}</p> }
        @else if (unpaid() && toPay()) { <p role="status">{{ t('offer.notCharged') }}</p> }
        @if (error(); as said) { <p class="problem" role="alert">{{ said }}</p> }
        <ul>
          @for (g of listed(); track g.id) {
            <li [attr.data-gift]="g.id">
              <div>
                <span class="what">{{ g.article }}</span>
                <span class="meta whom">{{ g.address ?? t('invite.forgotten') }}</span>
                <span class="meta">{{ t(state(g)) }} · {{ g.state === 'SENT' && g.expiresAt ? t('offer.until', { date: shortDate(g.expiresAt) }) : t('offer.offeredOn', { date: shortDate(g.createdAt) }) }}</span>
              </div>
              @if (g.state === 'UNPAID') {
                <span class="do">
                  <button type="button" class="send" [disabled]="busy()" (click)="pay(g)">{{ t('offer.pay') }}</button>
                  <button type="button" class="link" [disabled]="busy()" [attr.aria-label]="t('offer.cancelOf', { address: g.address ?? '' })" (click)="cancel(g)">{{ t('offer.cancel') }}</button>
                </span>
              } @else if (g.state === 'SENT' && g.resends > 0 && again()?.id !== g.id) {
                <button type="button" class="link" [disabled]="busy()" (click)="again.set({ id: g.id, address: g.address ?? '' })">{{ t('offer.again') }}</button>
              }
              @if (again()?.id === g.id && g.state === 'SENT') {
                <form (submit)="$event.preventDefault(); sendAgain()">
                  <label>{{ t('invite.address') }}
                    <input type="email" name="newAddress" required maxlength="254" autocomplete="off" [value]="again()!.address" (input)="again.set({ id: g.id, address: $any($event.target).value })">
                  </label>
                  <p>{{ t('offer.againTerms', { n: g.resends }) }}</p>
                  <button type="submit" class="send" [disabled]="busy() || !again()!.address.trim()">{{ t('offer.newLink') }}</button>
                  <button type="button" class="link" (click)="again.set(null)">{{ t('shop.back') }}</button>
                </form>
              }
            </li>
          }
        </ul>
      </section>
    }
  `,
  styles: `
    .gifts { padding: 1rem 1.1rem; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface); }
    h2 { margin: 0 0 0.75rem; font-size: 1.05rem; }
    form { display: flex; flex-wrap: wrap; align-items: end; gap: 0.6rem; }
    label { display: grid; flex: 1 1 100%; gap: 0.25rem; font-size: 0.85rem; color: var(--text-secondary); }
    input, select, textarea {
      box-sizing: border-box; width: 100%; min-width: 0; padding: 0.5rem 0.6rem; border: 1px solid var(--border);
      border-radius: 0.45rem; background: var(--bg); color: var(--text); font: inherit; font-size: 1rem;
    }
    p { flex-basis: 100%; margin: 0; font-size: 0.85rem; line-height: 1.5; color: var(--text-secondary); }
    .problem { color: var(--caution); }
    .done { color: var(--positive); }
    .send {
      padding: 0.45rem 1rem; border: 1px solid var(--accent); border-radius: 999px; background: var(--accent);
      color: var(--on-accent); font: inherit; font-size: 0.85rem; font-weight: 600; cursor: pointer;
    }
    .send:disabled { opacity: 0.6; cursor: default; }
    .link { padding: 0; border: 0; background: none; color: var(--accent); font: inherit; font-size: 0.85rem; text-decoration: underline; cursor: pointer; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.5rem 1rem; padding: 0.6rem 0; border-top: 1px solid var(--border); }
    li:first-child { border-top: 0; }
    li > div { display: grid; flex: 1 1 10rem; min-width: 0; }
    form { flex-basis: 100%; }
    form .link { align-self: center; }
    .what { font-weight: 600; }
    .whom { overflow-wrap: anywhere; }
    .meta { font-size: 0.85rem; color: var(--text-secondary); }
    .do { display: flex; align-items: center; gap: 0.75rem; }
  `,
})
export class MyGifts {
  private readonly offers = inject(OffersService);
  private readonly gifts = httpResource<OfferedGift[]>(() => '/api/me/gifts', { defaultValue: [] });

  /** back from the payment page without paying */
  readonly unpaid = input(false);

  protected readonly t = t;
  protected readonly shortDate = shortDate;
  /** Those to pay first, then the latest. */
  protected readonly listed = computed(() => {
    const all = this.gifts.hasValue() ? this.gifts.value() : [];
    const toPay = all.filter(g => g.state === 'UNPAID');
    return [...toPay, ...all.filter(g => g.state !== 'UNPAID')].slice(0, Math.max(LISTED, toPay.length));
  });
  protected readonly toPay = computed(() => this.listed().some(g => g.state === 'UNPAID'));
  /** the gift being sent again, and to which address */
  protected readonly again = signal<{ id: string; address: string } | null>(null);
  protected readonly busy = signal(false);
  protected readonly done = signal('');
  protected readonly error = signal('');

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    // the panel is far down the space: whoever left without paying is brought to it, once
    let shown = false;
    afterRenderEffect(() => {
      if (shown || !this.unpaid() || !this.toPay()) return;
      shown = true;
      host.scrollIntoView?.({ block: 'center' });
    });
  }

  protected state(g: OfferedGift) {
    return `offer.${g.state}` as const;
  }

  protected pay(g: OfferedGift) {
    return this.run(() => this.offers.pay(g.id));
  }

  protected sendAgain() {
    const { id, address } = this.again()!;
    if (!address.trim()) return;
    return this.run(async () => {
      await this.offers.sendAgain(id, address.trim());
      this.again.set(null);
      this.done.set(t('offer.sentAgain', { address: address.trim() }));
    });
  }

  protected cancel(g: OfferedGift) {
    return this.run(async () => {
      await this.offers.cancel(g.id);
      this.done.set(t('offer.cancelled', { address: g.address ?? '' }));
    });
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.done.set('');
    this.error.set('');
    try {
      await action();
    } catch (e) {
      this.error.set(refusal(e));
    } finally {
      this.busy.set(false);
      this.gifts.reload();
    }
  }
}
