import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** A place where the business's sessions take place. */
export interface Venue {
  id: string;
  name: string;
  address?: string | null;
  /** how to get there and in */
  accessNotes?: string | null;
  mapUrl?: string | null;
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

  remove(id: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/venues/${id}`));
  }
}
