import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface CustomerRow {
  id: string;
  firstName: string;
  lastName: string;
  email?: string;
  phone?: string;
  city?: string;
}

export interface Address {
  streetNo?: string;
  zip?: string;
  city?: string;
  region?: string;
  country?: string;
}

export interface SubscriptionRow {
  id: string;
  articleId: string;
  articleName?: string;
  from?: string;
  to?: string | null;
  quotaMax?: number | null;
  /** the sessions left, when their number is limited */
  credits?: number;
  active: boolean;
  /** a free pass for one session of the article, given by the owner */
  offered?: boolean;
  /** a free pass not used yet, but reserved by a booking to come */
  reserved?: boolean;
}

export interface RequestRow {
  id: string;
  articleId: string;
  articleName?: string;
  requestedAt: string;
  status: 'PENDING' | 'CONFIRMED' | 'CANCELLED';
}

export interface CustomerDetail {
  id: string;
  salutation?: string;
  firstName: string;
  lastName: string;
  birth?: string;
  gender?: string;
  email?: string;
  phone?: string;
  delivery?: Address;
  billing?: Address;
  notes?: string;
  subscriptions: SubscriptionRow[];
  requests: RequestRow[];
}

@Injectable({ providedIn: 'root' })
export class CustomersService {
  private readonly http = inject(HttpClient);

  /** Customers by name; {@code q} keeps those whose name, e-mail or phone contains it. */
  list(q: string): Promise<CustomerRow[]> {
    return firstValueFrom(this.http.get<CustomerRow[]>('/api/customers', { params: q ? { q } : {} }));
  }

  get(id: string): Promise<CustomerDetail> {
    return firstValueFrom(this.http.get<CustomerDetail>(`/api/customers/${id}`));
  }

  /** Gives a free pass for one session of the article, valid one month from today. */
  offerSession(customer: string, articleId: string): Promise<{ id: string; to: string }> {
    return firstValueFrom(this.http.post<{ id: string; to: string }>(`/api/customers/${customer}/free-passes`, { articleId }));
  }
}
