import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { day, money, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { Key, lang, t } from '../i18n/i18n';
import {
  BusinessOrder, ExerciseForSale, inLang, Kind, Licence, MarketplaceService, nameIn, Offer, Offered, openUrl, Pack, PackInput,
  Product, Purchase, Sale, Selling,
} from './marketplace.service';

/** A pack being written: a new one has no id. */
type Editing = PackInput & { id?: string };

/** What another business offers, whatever it is. */
interface OnOffer {
  kind: Kind;
  id: string;
  seller: string;
  name: string;
  description: string;
  price: string;
  /** exercises, or files and videos: their names */
  inside: string[];
  held: boolean;
  soldOut: boolean;
}

/**
 * The marketplace, for the business's owner. What it sells (packs of its exercises, digital and physical products), in
 * one list: to its clients, to other businesses, or both, each at its price. What other businesses sell, bought through
 * Stripe Checkout and paid to the seller; what it bought: packs, for its coaches' library, files to open, products to
 * collect at the seller's studio.
 */
@Component({
  selector: 'pta-marketplace-page',
  imports: [RouterLink],
  templateUrl: './marketplace-page.html',
})
export class MarketplacePage {
  private readonly service = inject(MarketplaceService);
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  protected readonly auth = inject(AuthService);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly nameIn = nameIn;
  protected readonly openUrl = openUrl;
  protected readonly day = day;

  protected readonly selling = signal<Selling[] | null>(null);
  protected readonly packs = signal<Pack[]>([]);
  protected readonly forSale = signal<ExerciseForSale[]>([]);
  protected readonly sales = signal<Sale[]>([]);
  protected readonly sellingError = signal<string | null>(null);

  private readonly packOffers = signal<Offer[] | null>(null);
  private readonly products = signal<Product[]>([]);
  protected readonly licences = signal<Licence[]>([]);
  protected readonly purchases = signal<Purchase[]>([]);
  protected readonly buyingError = signal<string | null>(null);

  protected readonly error = signal<string | null>(null);
  protected readonly editing = signal<Editing | null>(null);
  /** The one whose offers are being set. */
  protected readonly offering = signal<{ item: Selling; clients: Offered; businesses: Offered } | null>(null);
  protected readonly saving = signal(false);
  protected readonly buying = signal<string | null>(null);
  /** Back from a checkout: its order, as it goes. */
  protected readonly bought = signal<BusinessOrder | null>(null);
  protected readonly cancelled = this.query.has('cancelled');

  /** What other businesses offer: packs, digital products, then products. */
  protected readonly offers = computed<OnOffer[] | null>(() => {
    const packs = this.packOffers();
    if (!packs) return null;
    const by = (o: { seller: string; sellerName?: string | null }) => o.sellerName || o.seller;
    const others = this.products().map((p): OnOffer => ({
      kind: p.kind, id: p.id, seller: by(p), name: nameIn(p, lang()), description: p.descriptions?.[lang()] ?? p.description ?? '',
      price: this.price(p.price, p.currency), inside: p.holds, held: p.held, soldOut: p.soldOut,
    }));
    return [
      ...packs.map((o): OnOffer => ({
        kind: 'EXERCISES', id: o.id, seller: by(o), name: inLang(o.title, lang()), description: inLang(o.description, lang()),
        price: this.price(o.price, o.currency), inside: o.items.map(x => inLang(x.name, lang())), held: o.held, soldOut: false,
      })),
      ...others.filter(o => o.kind === 'DIGITAL'), ...others.filter(o => o.kind === 'PRODUCT'),
    ];
  });

  constructor() {
    this.loadSelling();
    this.loadBuying();
    const order = this.query.get('order');
    const seller = this.query.get('seller');
    if (order && seller) this.follow(order, seller, 0);
  }

  private async loadSelling() {
    try {
      const [selling, packs, forSale, sales] = await Promise.all([this.service.selling(), this.service.packs(), this.service.forSale(), this.service.sales()]);
      this.selling.set(selling);
      this.packs.set(packs);
      this.forSale.set(forSale);
      this.sales.set(sales);
      this.sellingError.set(null);
    } catch (e) {
      this.sellingError.set(problemDetail(e));
    }
  }

  private async loadBuying() {
    try {
      const [offers, products, licences, purchases] = await Promise.all([this.service.offers(), this.service.products(), this.service.licences(), this.service.purchases()]);
      this.products.set(products);
      this.packOffers.set(offers);
      this.licences.set(licences);
      this.purchases.set(purchases);
      this.buyingError.set(null);
    } catch (e) {
      this.buyingError.set(problemDetail(e));
    }
  }

  /** The order of what was bought: asked again a few times while the payment is on its way. */
  private follow(order: string, seller: string, attempt: number) {
    this.service.order(order, seller).then(o => {
      this.bought.set(o);
      if ((o.status === 'PENDING' || o.status === 'PAID') && attempt < 5) {
        setTimeout(() => this.follow(order, seller, attempt + 1), 2000);
      } else if (o.status === 'ACTIVATED') {
        this.loadBuying();
      }
    }).catch(e => this.error.set(problemDetail(e)));
  }

  protected price(amount: number | null | undefined, currency?: string | null): string {
    return amount == null ? '' : money(amount, currency || this.auth.currency());
  }

  protected kindName(kind: Kind): string {
    return t(`badges.type.${kind}` as Key);
  }

  protected inside(item: Selling): string {
    return item.kind === 'EXERCISES' ? t('marketplace.exercisesN', { n: item.count })
      : item.kind === 'DIGITAL' ? t('marketplace.contentsN', { n: item.count }) : '';
  }

  protected orderSaid(o: BusinessOrder): string {
    const said = o.status !== 'ACTIVATED' && o.status !== 'PAID' ? o.status : o.product ? 'COLLECT' : o.digital ? 'OPEN' : o.status;
    return t(`marketplace.order.${said}` as Key, { name: o.articleName });
  }

  // offering something, to whom and at which price

  protected offer(item: Selling) {
    this.error.set(null);
    this.editing.set(null);
    this.offering.set({ item, clients: { ...item.clients }, businesses: { ...item.businesses } });
  }

  protected set(audience: 'clients' | 'businesses', change: Partial<Offered>) {
    this.offering.update(o => o && ({ ...o, [audience]: { ...o[audience], ...change } }));
  }

  protected amount(value: string): number | null {
    return value === '' ? null : Number(value);
  }

  protected async saveOffer() {
    const o = this.offering();
    if (!o) return;
    if ([o.clients, o.businesses].some(a => a.on && !(a.price && a.price > 0))) return this.error.set(t('marketplace.priceRequired'));
    await this.run(async () => {
      await this.service.offer(o.item, o.clients, o.businesses);
      this.offering.set(null);
      await this.loadSelling();
    });
  }

  // writing a pack

  protected create() {
    this.error.set(null);
    this.offering.set(null);
    this.editing.set({ title: {}, description: {}, exercises: [], price: null, status: 'DRAFT' });
  }

  protected edit(id: string) {
    const p = this.packs().find(x => x.id === id);
    if (!p) return;
    this.error.set(null);
    this.offering.set(null);
    this.editing.set({ id: p.id, title: { ...p.title }, description: { ...p.description }, exercises: [...p.exercises], price: p.price, status: p.status });
  }

  protected setText(field: 'title' | 'description', value: string) {
    this.editing.update(e => e && ({ ...e, [field]: { ...e[field], [lang()]: value } }));
  }

  protected toggle(exercise: string, on: boolean) {
    this.editing.update(e => e && ({ ...e, exercises: on ? [...e.exercises, exercise] : e.exercises.filter(x => x !== exercise) }));
  }

  /** Saves the pack; a new one is then offered, to whom and at which price being asked next. */
  protected async save() {
    const e = this.editing();
    if (!e) return;
    if (!inLang(e.title, lang()).trim()) return this.error.set(t('marketplace.titleRequired'));
    const { id, ...pack } = e;
    await this.run(async () => {
      const saved = id ? await this.service.save(id, pack) : await this.service.create(pack);
      this.editing.set(null);
      await this.loadSelling();
      const item = id || !pack.exercises.length ? undefined : this.selling()?.find(s => s.id === saved.id);
      if (item) this.offer(item);
    });
  }

  protected async remove(pack: string) {
    await this.run(async () => {
      await this.service.remove(pack);
      await this.loadSelling();
    });
  }

  private async run(action: () => Promise<void>) {
    this.saving.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (err) {
      this.error.set(problemDetail(err));
    } finally {
      this.saving.set(false);
    }
  }

  // buying

  protected async buy(o: OnOffer) {
    this.buying.set(o.id);
    this.error.set(null);
    try {
      this.go(await this.service.buy(o.kind, o.id, lang()));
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
