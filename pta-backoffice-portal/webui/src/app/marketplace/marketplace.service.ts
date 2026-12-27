import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Texts = Partial<Record<string, string>>;
export type PackStatus = 'DRAFT' | 'PUBLISHED' | 'WITHDRAWN';

/** What a business sells here. */
export type Kind = 'EXERCISES' | 'DIGITAL' | 'PRODUCT';

/** To whom something is offered: on sale or not, at which price. */
export interface Offered {
  on: boolean;
  price?: number | null;
}

/** Something the business sells: a pack, a digital or a physical product. */
export interface Selling {
  kind: Kind;
  id: string;
  /** its article in the shop, if it has one */
  article?: string | null;
  /** its own name; a pack has one by language only */
  name?: string;
  names: Texts;
  /** exercises, or files and links */
  count: number;
  soldOut: boolean;
  clients: Offered;
  businesses: Offered;
}

/** What the owner writes of a pack; its price for other businesses and its status are set when it is offered. */
export interface PackInput {
  title: Texts;
  description: Texts;
  exercises: string[];
  price?: number | null;
  status: PackStatus;
}

export interface Pack extends PackInput {
  id: string;
  currency?: string | null;
  updatedAt: string;
}

/** An exercise of the business for sale, that a pack may hold. */
export interface ExerciseForSale {
  id: string;
  name: Texts;
  level: string;
}

/** A pack another business sells, with what it holds. */
export interface Offer extends Pack {
  seller: string;
  sellerName?: string | null;
  items: { id: string; name: Texts; description?: Texts; level: string }[];
  held: boolean;
}

/** A product or digital product another business offers. */
export interface Product {
  kind: 'DIGITAL' | 'PRODUCT';
  id: string;
  seller: string;
  sellerName?: string | null;
  name: string;
  names: Texts;
  description?: string | null;
  descriptions: Texts;
  price: number;
  currency?: string | null;
  soldOut: boolean;
  /** the titles of the files and videos of a digital one */
  holds: string[];
  /** a digital one, bought already */
  held: boolean;
}

export interface Sale {
  order: string;
  buyer: string;
  buyerName?: string | null;
  name?: string;
  names: Texts;
  at: string;
}

/** A product or digital product the business bought. */
export interface Purchase {
  order: string;
  seller: string;
  sellerName?: string | null;
  article: string;
  kind: 'DIGITAL' | 'PRODUCT';
  name: string;
  names: Texts;
  at: string;
  /** when it was collected */
  handedOverAt?: string | null;
  contents: { id: string; title: string; url?: string | null }[];
  /** the seller's studios, while it is still to be collected */
  venues: { name: string; address?: string | null }[];
}

export interface Licence {
  pack: string;
  seller: string;
  sellerName?: string | null;
  title: Texts;
  exercises: string[];
  at: string;
}

/** The order of what was bought, back from the checkout. */
export interface BusinessOrder {
  id: string;
  status: 'PENDING' | 'PAID' | 'ACTIVATED' | 'EXPIRED' | 'FAILED' | 'REFUNDED';
  articleName: string;
  amount: number;
  currency: string;
  product?: boolean;
  digital?: boolean;
}

@Injectable({ providedIn: 'root' })
export class MarketplaceService {
  private readonly http = inject(HttpClient);

  selling(): Promise<Selling[]> {
    return firstValueFrom(this.http.get<Selling[]>('/api/marketplace/selling'));
  }

  /** Offers it to the business's customers, to other businesses, both or none. */
  offer(item: Selling, clients: Offered, businesses: Offered): Promise<void> {
    return firstValueFrom(this.http.put<void>(`/api/marketplace/selling/${item.kind}/${item.id}`, { clients, businesses }));
  }

  products(): Promise<Product[]> {
    return firstValueFrom(this.http.get<Product[]>('/api/marketplace/products'));
  }

  purchases(): Promise<Purchase[]> {
    return firstValueFrom(this.http.get<Purchase[]>('/api/marketplace/purchases'));
  }

  packs(): Promise<Pack[]> {
    return firstValueFrom(this.http.get<Pack[]>('/api/marketplace/packs'));
  }

  forSale(): Promise<ExerciseForSale[]> {
    return firstValueFrom(this.http.get<ExerciseForSale[]>('/api/marketplace/exercises'));
  }

  create(pack: PackInput): Promise<Pack> {
    return firstValueFrom(this.http.post<Pack>('/api/marketplace/packs', pack));
  }

  save(id: string, pack: PackInput): Promise<Pack> {
    return firstValueFrom(this.http.put<Pack>(`/api/marketplace/packs/${id}`, pack));
  }

  remove(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/marketplace/packs/${id}`));
  }

  sales(): Promise<Sale[]> {
    return firstValueFrom(this.http.get<Sale[]>('/api/marketplace/sales'));
  }

  offers(): Promise<Offer[]> {
    return firstValueFrom(this.http.get<Offer[]>('/api/marketplace/offers'));
  }

  licences(): Promise<Licence[]> {
    return firstValueFrom(this.http.get<Licence[]>('/api/marketplace/licences'));
  }

  /** Stripe's checkout for a pack or a product, on the seller's account: where to send the owner. */
  async buy(kind: Kind, id: string, language: string): Promise<string> {
    const link = await firstValueFrom(this.http.post<{ url: string }>(`/api/marketplace/${kind === 'EXERCISES' ? 'offers' : 'products'}/${id}/buy`, null, { params: { language } }));
    return link.url;
  }

  order(id: string, seller: string): Promise<BusinessOrder> {
    return firstValueFrom(this.http.get<BusinessOrder>(`/api/marketplace/orders/${id}`, { params: { seller } }));
  }
}

/** Where a file or video bought is opened. */
export function openUrl(purchase: Purchase, content: { id: string; url?: string | null }): string {
  return content.url ?? `/api/marketplace/purchases/${purchase.article}/files/${content.id}`;
}

/** The name in the language, else its own (a pack has none), else as {@link inLang}. */
export function nameIn(item: { name?: string; names?: Texts }, lang: string): string {
  return item.names?.[lang] ?? item.name ?? inLang(item.names, lang);
}

/** The text in the language, else in English, else the first it has. */
export function inLang(texts: Texts | null | undefined, lang: string): string {
  if (!texts) return '';
  return texts[lang] ?? texts['en'] ?? Object.values(texts).find(v => !!v) ?? '';
}
