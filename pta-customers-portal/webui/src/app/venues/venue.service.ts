import { httpResource } from '@angular/common/http';
import { Injectable } from '@angular/core';

import type { Position } from '@pta/webui-kit/map/venue-map';

/** Where sessions take place, as served by `GET /api/venues` (source of truth: pta-booking). */
export interface Venue {
  id: string;
  name: string;
  address?: string | null;
  accessNotes?: string | null;
  /** The business's own link to a map. */
  mapUrl?: string | null;
  position?: Position | null;
  /** ISO code: the map covers some countries only. */
  country?: string | null;
}

@Injectable({ providedIn: 'root' })
export class VenueService {
  /** Read once: the menu leads to them only when there are some. */
  readonly venues = httpResource<Venue[]>(() => '/api/venues', { defaultValue: [] });
}
