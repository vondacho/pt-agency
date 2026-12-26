import { HttpClient, HttpErrorResponse, httpResource } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { lang } from '../i18n/i18n';
import { Texts } from '../i18n/translated';
import { NAVIGATE_AWAY } from '../shop/payment.service';
import { Session } from '../sessions/session.model';

/** Where an appointment takes place. */
export type Format = 'HOME' | 'REMOTE' | 'GYM';

/** A service booked in a free slot of the coach, as served by `/api/appointments/services`. */
export interface Service {
  id: string;
  name: string;
  names?: Texts;
  description?: string;
  descriptions?: Texts;
  durationMinutes: number;
  /** The session's price in each format. */
  formats: { format: Format; price: number }[];
  maxPeople: number;
  equipmentIncluded: boolean;
  /** The business's trial that opens it, if one is on sale: offered to newcomers. */
  trial?: { id: string; name: string; names?: Texts; price?: number | null } | null;
}

export interface Slot {
  /** ISO local date-time, e.g. `2026-12-07T09:00:00` */
  start: string;
  end: string;
}

export interface Gym {
  id: string;
  name: string;
  address?: string;
}

/** What the participant books. */
export interface NewAppointment {
  service: string;
  format: Format;
  start: string;
  people: number;
  address?: string;
  postcode?: string;
  venue?: string;
}

/** What to ask for free slots; nothing while the choice is not complete. */
export interface SlotQuery {
  service: string;
  format: Format;
  from: string;
  to: string;
  postcode?: string;
}

@Injectable({ providedIn: 'root' })
export class AppointmentService {
  private readonly http = inject(HttpClient);

  readonly services = httpResource<Service[]>(() => '/api/appointments/services', { defaultValue: [] });
  readonly gyms = httpResource<Gym[]>(() => '/api/appointments/gyms', { defaultValue: [] });

  slotsFor(query: Signal<SlotQuery | undefined>) {
    return httpResource<Slot[]>(() => {
      const q = query();
      if (!q) return undefined;
      const params: Record<string, string> = { service: q.service, format: q.format, from: q.from, to: q.to };
      if (q.postcode) params['postcode'] = q.postcode;
      return { url: '/api/appointments/slots', params };
    }, { defaultValue: [] });
  }

  private readonly navigateAway = inject(NAVIGATE_AWAY);

  book(appointment: NewAppointment): Promise<Session> {
    return firstValueFrom(this.http.post<Session>('/api/me/appointments', appointment));
  }

  /** Holds the slot and sends the participant to Stripe's page (in their language); booked once paid. */
  async payAndBook(appointment: NewAppointment): Promise<void> {
    const started = await firstValueFrom(this.http.post<{ id: string; checkoutUrl: string }>('/api/me/appointments/checkout',
      appointment, { params: { language: lang() } }));
    this.navigateAway(started.checkoutUrl);
  }
}

/** The code of pta-booking's refusal, to say it in the participant's language. */
export function refusalCode(error: unknown): string | undefined {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: unknown } | null)?.code;
    if (typeof code === 'string') return code;
  }
  return undefined;
}
