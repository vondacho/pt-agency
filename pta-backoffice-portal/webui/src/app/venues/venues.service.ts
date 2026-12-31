import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { lang } from '../i18n/i18n';
import type { Position } from '@pta/webui-kit/map/venue-map';

/** A place where the business's sessions take place. */
export interface Venue {
  id: string;
  name: string;
  address?: string | null;
  /** how to get there and in */
  accessNotes?: string | null;
  /** instead of the map at its position */
  mapUrl?: string | null;
  position?: Position | null;
  /** ISO code; absent for a venue registered before it was asked */
  country?: string | null;
}

/** Where an address may be. */
export interface Place extends Position {
  label: string;
}

@Injectable({ providedIn: 'root' })
export class VenuesService {
  private readonly http = inject(HttpClient);

  readonly venues = httpResource<Venue[]>(() => '/api/venues', { defaultValue: [] });

  save(id: string | null, venue: Omit<Venue, 'id'>): Promise<Venue> {
    return firstValueFrom(id
      ? this.http.put<Venue>(`/api/venues/${id}`, venue)
      : this.http.post<Venue>('/api/venues', venue));
  }

  /** The places the address may be, the likeliest first. */
  find(address: string): Promise<Place[]> {
    return firstValueFrom(this.http.get<Place[]>('/api/geocode', { params: { q: address, lang: lang() } }));
  }

  remove(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/venues/${id}`));
  }
}
