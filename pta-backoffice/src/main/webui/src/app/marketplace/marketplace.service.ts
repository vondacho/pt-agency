import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Texts = Partial<Record<string, string>>;
export type PackStatus = 'DRAFT' | 'PUBLISHED' | 'WITHDRAWN';

/** What the owner writes of a pack: its price is in the business's currency. */
export interface PackInput {
  title: Texts;
  description: Texts;
  exercises: string[];
  price: number | null;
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

export interface Sale {
  buyer: string;
  buyerName?: string | null;
  pack: string;
  title: Texts;
  exercises: number;
  at: string;
}

export interface Licence {
  pack: string;
  seller: string;
  sellerName?: string | null;
  title: Texts;
  exercises: string[];
  at: string;
}

/** The order of a pack bought, back from the checkout. */
export interface LicenceOrder {
  id: string;
  status: 'PENDING' | 'PAID' | 'ACTIVATED' | 'EXPIRED' | 'FAILED' | 'REFUNDED';
  articleName: string;
  amount: number;
  currency: string;
}

@Injectable({ providedIn: 'root' })
export class MarketplaceService {
  private readonly http = inject(HttpClient);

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

  /** Stripe's checkout for the pack, on the seller's account: where to send the owner. */
  async buy(pack: string, language: string): Promise<string> {
    const link = await firstValueFrom(this.http.post<{ url: string }>(`/api/marketplace/offers/${pack}/buy`, null, { params: { language } }));
    return link.url;
  }

  order(id: string, seller: string): Promise<LicenceOrder> {
    return firstValueFrom(this.http.get<LicenceOrder>(`/api/marketplace/orders/${id}`, { params: { seller } }));
  }
}

/** The text in the language, else in English, else the first it has. */
export function inLang(texts: Texts | null | undefined, lang: string): string {
  if (!texts) return '';
  return texts[lang] ?? texts['en'] ?? Object.values(texts).find(v => !!v) ?? '';
}
