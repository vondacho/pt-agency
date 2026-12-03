import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Day = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';
export type Format = 'HOME' | 'GYM' | 'REMOTE';

/** Opening hours on a day of the week; no format: all of them. */
export interface Hours {
  day: Day;
  from: string;
  to: string;
  formats: Format[];
}

export interface DaysOff {
  from: string;
  to: string;
  note?: string | null;
}

/** When the coach takes appointments. */
export interface Availability {
  week: Hours[];
  daysOff: DaysOff[];
  /** kept free between two sessions (travel) */
  bufferMinutes: number;
  /** how long before its start an appointment can still be booked */
  noticeMinutes: number;
  /** the interval between two possible starts */
  stepMinutes: number;
  /** postcodes (or their beginnings) of the home visits; none: anywhere */
  homeAreas: string[];
}

@Injectable({ providedIn: 'root' })
export class AvailabilityService {
  private readonly http = inject(HttpClient);

  get(): Promise<Availability> {
    return firstValueFrom(this.http.get<Availability>('/api/availability'));
  }

  save(availability: Availability): Promise<Availability> {
    return firstValueFrom(this.http.put<Availability>('/api/availability', availability));
  }
}
