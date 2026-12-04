import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type Portal = 'WWW' | 'BACKOFFICE' | 'WORKSPACE';
export type Role = 'owner' | 'staff' | 'coach';
export const ROLES: Role[] = ['owner', 'staff', 'coach'];
export const OFFERINGS = ['APPOINTMENTS', 'GROUP_CLASSES', 'PASSES'];

export interface Host {
  host: string;
  portal: Portal;
}

export interface Summary {
  id: string;
  name: string;
  status: 'ACTIVE' | 'SUSPENDED';
  currency?: string | null;
  offerings: string[];
  hosts: Host[];
  /** its organization exists at the sign-in */
  signIn: boolean;
  /** the languages its portals speak (none: all), and the default one */
  languages?: string[];
  defaultLanguage?: string | null;
}

/** Someone working for the business; pending: has not chosen a password or confirmed their e-mail yet. */
export interface Person {
  id: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
  roles: Role[];
  pending: boolean;
}

export interface Business extends Summary {
  people: Person[];
}

export interface BusinessInput {
  name: string;
  status: 'ACTIVE' | 'SUSPENDED';
  currency: string;
  offerings: string[];
  hosts: Host[];
  languages: string[];
  defaultLanguage: string;
}

/** The languages the portals speak. */
export const LANGUAGES = ['fr', 'en', 'de', 'es', 'pt'];

export interface PersonInput {
  email: string;
  firstName?: string;
  lastName?: string;
  roles: Role[];
}

@Injectable({ providedIn: 'root' })
export class BusinessesService {
  private readonly http = inject(HttpClient);

  all(): Promise<Summary[]> {
    return firstValueFrom(this.http.get<Summary[]>('/api/businesses'));
  }

  one(id: string): Promise<Business> {
    return firstValueFrom(this.http.get<Business>(`/api/businesses/${id}`));
  }

  save(id: string, input: BusinessInput): Promise<Business> {
    return firstValueFrom(this.http.put<Business>(`/api/businesses/${id}`, input));
  }

  person(id: string, input: PersonInput): Promise<Business> {
    return firstValueFrom(this.http.put<Business>(`/api/businesses/${id}/people`, input));
  }
}
