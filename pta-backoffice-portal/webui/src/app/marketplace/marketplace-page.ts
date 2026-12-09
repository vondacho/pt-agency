import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

import { day, money, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { Key, lang, t } from '../i18n/i18n';
import {
  ExerciseForSale, inLang, Licence, LicenceOrder, MarketplaceService, Offer, Pack, PackInput, PackStatus, Sale,
} from './marketplace.service';

/** A pack being written: a new one has no id. */
type Editing = PackInput & { id?: string };

/**
 * The business in the marketplace, for its owner: the packs of its exercises for sale it sells to other businesses
 * (written in the portal's language, priced in the business's currency) and who bought them; the packs other
 * businesses sell, bought through Stripe Checkout and paid to the seller; the packs it holds, which its coaches find
 * in their library.
 */
@Component({
  selector: 'pta-marketplace-page',
  templateUrl: './marketplace-page.html',
})
export class MarketplacePage {
  private readonly service = inject(MarketplaceService);
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  protected readonly auth = inject(AuthService);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly day = day;

  protected readonly packs = signal<Pack[] | null>(null);
  protected readonly forSale = signal<ExerciseForSale[]>([]);
  protected readonly sales = signal<Sale[]>([]);
  protected readonly offers = signal<Offer[] | null>(null);
  protected readonly licences = signal<Licence[]>([]);
  protected readonly loadError = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly editing = signal<Editing | null>(null);
  protected readonly saving = signal(false);
  protected readonly buying = signal<string | null>(null);
  /** Back from the checkout of a pack bought: its order, as it goes. */
  protected readonly bought = signal<LicenceOrder | null>(null);
  protected readonly cancelled = this.query.has('cancelled');

  constructor() {
    this.load();
    const order = this.query.get('order');
    const seller = this.query.get('seller');
    if (order && seller) this.follow(order, seller, 0);
  }

  protected load() {
    Promise.all([this.service.packs(), this.service.forSale(), this.service.sales(), this.service.offers(), this.service.licences()])
      .then(([packs, forSale, sales, offers, licences]) => {
        this.packs.set(packs);
        this.forSale.set(forSale);
        this.sales.set(sales);
        this.offers.set(offers);
        this.licences.set(licences);
      })
      .catch(e => this.loadError.set(problemDetail(e)));
  }

  /** The order of a pack bought: asked again a few times while the payment is on its way. */
  private follow(order: string, seller: string, attempt: number) {
    this.service.order(order, seller).then(o => {
      this.bought.set(o);
      if ((o.status === 'PENDING' || o.status === 'PAID') && attempt < 5) {
        setTimeout(() => this.follow(order, seller, attempt + 1), 2000);
      } else if (o.status === 'ACTIVATED') {
        this.load();
      }
    }).catch(e => this.error.set(problemDetail(e)));
  }

  protected price(amount: number | null | undefined, currency: string | null | undefined): string {
    return amount == null ? '' : money(amount, currency || this.auth.currency());
  }

  protected statusName(status: PackStatus): string {
    return t(`marketplace.status.${status}` as Key);
  }

  protected orderSaid(o: LicenceOrder): string {
    return t(`marketplace.order.${o.status}` as Key, { name: o.articleName });
  }

  // writing a pack

  protected create() {
    this.error.set(null);
    this.editing.set({ title: {}, description: {}, exercises: [], price: null, status: 'DRAFT' });
  }

  protected edit(p: Pack) {
    this.error.set(null);
    this.editing.set({ id: p.id, title: { ...p.title }, description: { ...p.description }, exercises: [...p.exercises], price: p.price, status: p.status });
  }

  protected setText(field: 'title' | 'description', value: string) {
    this.editing.update(e => e && ({ ...e, [field]: { ...e[field], [lang()]: value } }));
  }

  protected setPrice(value: string) {
    this.editing.update(e => e && ({ ...e, price: value === '' ? null : Number(value) }));
  }

  protected toggle(exercise: string, on: boolean) {
    this.editing.update(e => e && ({ ...e, exercises: on ? [...e.exercises, exercise] : e.exercises.filter(x => x !== exercise) }));
  }

  /** Saves it, publishing or withdrawing it when told. */
  protected async save(status?: PackStatus) {
    const e = this.editing();
    if (!e) return;
    if (!inLang(e.title, lang()).trim()) return this.error.set(t('marketplace.titleRequired'));
    this.saving.set(true);
    this.error.set(null);
    const { id, ...pack } = { ...e, status: status ?? e.status };
    try {
      if (id) await this.service.save(id, pack); else await this.service.create(pack);
      this.editing.set(null);
      this.load();
    } catch (err) {
      this.error.set(problemDetail(err));
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove(p: Pack) {
    this.error.set(null);
    try {
      await this.service.remove(p.id);
      this.load();
    } catch (err) {
      this.error.set(problemDetail(err));
    }
  }

  // buying

  protected async buy(o: Offer) {
    this.buying.set(o.id);
    this.error.set(null);
    try {
      this.go(await this.service.buy(o.id, lang()));
    } catch (err) {
      this.error.set(problemDetail(err));
      this.buying.set(null);
    }
  }

  /** Leaves for Stripe's checkout. */
  protected go(url: string) {
    window.location.assign(url);
  }
}
