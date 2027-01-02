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
  /** who they were is erased: no name any more */
  former?: boolean;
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
  /** the account is closed; absent while it is open */
  closed?: { by: 'CLIENT' | 'OWNER'; at?: string };
  /** their account is closed, and who they were is the owner's to know; with {@code closed}: not even theirs any more, being erased */
  former?: boolean;
}

/** What closing a customer's account changes. */
export interface Closure {
  /** the sessions cancelled, {@code late} of them too late to be given back; absent when the planning does not say */
  sessions?: number;
  late?: number;
  subscriptions: number;
  keptUntil: string;
}

@Injectable({ providedIn: 'root' })
export class CustomersService {
  private readonly http = inject(HttpClient);

  /** Customers by name; {@code q} keeps those whose name, e-mail or phone contains it; {@code closed}: whose account is closed. */
  list(q: string, closed = false): Promise<CustomerRow[]> {
    return firstValueFrom(this.http.get<CustomerRow[]>('/api/customers', { params: { ...(q ? { q } : {}), ...(closed ? { closed } : {}) } }));
  }

  /** What closing the account changes. */
  closure(id: string): Promise<Closure> {
    return firstValueFrom(this.http.get<Closure>(`/api/customers/${id}/closure`));
  }

  close(id: string): Promise<Closure> {
    return firstValueFrom(this.http.post<Closure>(`/api/customers/${id}/closure`, {}));
  }

  /** What they paid for and have not collected; absent when it cannot be read. */
  toCollect(id: string): Promise<{ toCollect?: string[] }> {
    return firstValueFrom(this.http.get<{ toCollect?: string[] }>(`/api/customers/${id}/erasure`));
  }

  /** For good. */
  erase(id: string): Promise<void> {
    return firstValueFrom(this.http.post<void>(`/api/customers/${id}/erasure`, {}));
  }

  /** {@code told}: false when the e-mail did not leave. */
  resetSecondFactor(id: string): Promise<{ told: boolean }> {
    return firstValueFrom(this.http.delete<{ told: boolean }>(`/api/customers/${id}/second-factor`));
  }

  reopen(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/customers/${id}/closure`));
  }

  get(id: string): Promise<CustomerDetail> {
    return firstValueFrom(this.http.get<CustomerDetail>(`/api/customers/${id}`));
  }

  /** Gives a free pass for one session of the article, valid one month from today. */
  offerSession(customer: string, articleId: string): Promise<{ id: string; to: string }> {
    return firstValueFrom(this.http.post<{ id: string; to: string }>(`/api/customers/${customer}/free-passes`, { articleId }));
  }
}
