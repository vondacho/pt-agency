import { httpResource } from '@angular/common/http';
import { afterNextRender, Component, computed, ElementRef, inject, input, linkedSignal, output, signal } from '@angular/core';

import { lang, LANG_NAMES, languages, multilingual, t, tp } from '../i18n/i18n';
import { translated } from '../i18n/translated';
import { CatalogueItem, price } from '../me/my-space.model';
import { OffersService, refusal } from './offers.service';

/** The longest message to go with a gift. */
export const LONGEST_MESSAGE = 300;

/** In the shop: offer a pass or a subscription to someone, by e-mail; paid online first. */
@Component({
  selector: 'pta-offer-form',
  template: `
    <form [attr.aria-label]="t('offer.title', { name: name() })" (submit)="$event.preventDefault(); offer()">
      <strong>{{ t('offer.title', { name: name() }) }}</strong>
      <label>{{ t('invite.address') }}
        <input type="email" name="address" required maxlength="254" autocomplete="off" [value]="address()" (input)="address.set($any($event.target).value)">
      </label>
      @if (multilingual()) {
        <label>{{ t('invite.language') }}
          <select name="language" (change)="language.set($any($event.target).value)">
            @for (l of languages(); track l) { <option [value]="l" [selected]="l === language()">{{ langNames[l] }}</option> }
          </select>
        </label>
      }
      <label>{{ t('offer.message', { n: longest }) }}
        <textarea name="message" rows="3" [maxLength]="longest" [value]="message()" (input)="message.set($any($event.target).value)"></textarea>
      </label>
      <p>{{ t('offer.terms') }} @if (reward(); as n) { <strong>{{ tp(item().sessions ? 'reward.forPass' : 'reward.forSubscription', n) }}</strong> }</p>
      @if (error(); as said) { <p class="problem" role="alert">{{ said }}</p> }
      <button type="submit" class="send" [disabled]="busy() || !address().trim()">{{ busy() ? t('shop.opening') : t('offer.payIt', { price: price(item().price) }) }}</button>
      <button type="button" class="link" (click)="closed.emit()">{{ t('shop.back') }}</button>
    </form>
  `,
  styles: `
    :host { flex-basis: 100%; }
    form { display: flex; flex-wrap: wrap; align-items: end; gap: 0.6rem; }
    label { display: grid; flex: 1 1 100%; gap: 0.25rem; font-size: 0.85rem; color: var(--text-secondary); }
    input, select, textarea {
      box-sizing: border-box; width: 100%; min-width: 0; padding: 0.5rem 0.6rem; border: 1px solid var(--border);
      border-radius: 0.45rem; background: var(--bg); color: var(--text); font: inherit; font-size: 1rem;
    }
    p { flex-basis: 100%; margin: 0; font-size: 0.85rem; line-height: 1.5; color: var(--text-secondary); }
    .problem { color: var(--caution); }
    form > strong { flex-basis: 100%; }
    form .link { align-self: center; }
    .send {
      padding: 0.45rem 1rem; border: 1px solid var(--accent); border-radius: 999px; background: var(--accent);
      color: var(--on-accent); font: inherit; font-size: 0.85rem; font-weight: 600; cursor: pointer;
    }
    .send:disabled { opacity: 0.6; cursor: default; }
    .link { padding: 0; border: 0; background: none; color: var(--accent); font: inherit; font-size: 0.85rem; text-decoration: underline; cursor: pointer; }
  `,
})
export class OfferForm {
  private readonly offers = inject(OffersService);

  readonly item = input.required<CatalogueItem>();
  readonly closed = output<void>();

  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly price = price;
  protected readonly languages = languages;
  protected readonly multilingual = multilingual;
  protected readonly langNames = LANG_NAMES;
  protected readonly longest = LONGEST_MESSAGE;

  protected readonly address = signal('');
  protected readonly message = signal('');
  /** the e-mail's: the site's, whenever that changes, until another is picked */
  protected readonly language = linkedSignal<string>(() => lang());
  /** the months or sessions they get if a new client uses it; none: nothing, or not known */
  private readonly rewards = httpResource<Record<string, number>>(() => '/api/me/reward-offers');
  protected readonly reward = computed(() => (this.rewards.hasValue() ? this.rewards.value()[this.item().id] : undefined));
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    afterNextRender(() => host.querySelector('input')?.focus());
  }

  protected name(): string {
    return translated(this.item().name, this.item().names);
  }

  protected async offer() {
    const address = this.address().trim();
    if (!address || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      const leaving = await this.offers.offer({ article: this.item().id, address, language: this.language(), message: this.message().trim() });
      if (!leaving) {
        // kept, to be paid from My space: not offered twice from here
        this.address.set('');
        this.error.set(t('offer.notOpened'));
      }
    } catch (e) {
      this.error.set(refusal(e));
    } finally {
      this.busy.set(false);
    }
  }
}
