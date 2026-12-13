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

/** A file of a business's brand; a picture's size when known. */
export interface BrandFile {
  name: string;
  contentType: string;
  size: number;
  width?: number | null;
  height?: number | null;
}

/** The names the portals look for (several banners: banner-1, banner-2, … in that order). */
export const BRAND_FILES = [
  'logo.svg', 'logo.png', 'banner-1.jpg', 'banner-2.jpg', 'banner-3.jpg', 'banner.jpg',
  'favicon.svg', 'favicon.png', 'favicon.ico', 'theme.css', 'messages.json',
];
/** A brand file's name, as pta-tenant takes it. */
export const BRAND_FILE = /^[a-z0-9][a-z0-9_-]*\.(svg|png|jpg|webp|ico|css|json)$/;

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

  files(id: string): Promise<BrandFile[]> {
    return firstValueFrom(this.http.get<BrandFile[]>(`/api/businesses/${id}/files`));
  }

  /** The raw bytes, as octet-stream: a JSON file (messages.json) is sent as it is, not parsed. */
  saveFile(id: string, name: string, file: Blob): Promise<BrandFile> {
    return firstValueFrom(this.http.put<BrandFile>(`/api/businesses/${id}/files/${name}`, file,
      { headers: { 'Content-Type': 'application/octet-stream' } }));
  }

  removeFile(id: string, name: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/businesses/${id}/files/${name}`));
  }

  person(id: string, input: PersonInput): Promise<Business> {
    return firstValueFrom(this.http.put<Business>(`/api/businesses/${id}/people`, input));
  }
}
