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
  /** its roles exist at the sign-in; absent: the sign-in service does not say */
  signIn?: boolean;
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

/** A business and who works for it; absent: the sign-in service does not say. */
export interface Business extends Summary {
  people?: Person[];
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
/** The names the portals look for, as patterns: the logo, the banner or the numbered banners, the favicon, colours, wording. */
const STANDARD_BRAND_FILE =
  /^(logo\.(svg|png)|banner(-[1-9][0-9]?)?\.(jpg|webp|png|svg)|favicon\.(svg|png|ico)|theme\.css|messages\.json)$/;

/**
 * The brand file a file dropped in the console is, from its own name: in lower case, .jpeg as .jpg
 * (`Banner-2.JPEG` is banner-2.jpg); null when its name is none the portals look for.
 */
export function brandFileName(fileName: string): string | null {
  const name = fileName.toLowerCase().replace(/\.jpeg$/, '.jpg');
  return STANDARD_BRAND_FILE.test(name) ? name : null;
}

export interface OwnerInput {
  email: string;
  firstName?: string;
  lastName?: string;
}

@Injectable({ providedIn: 'root' })
export class BusinessesService {
  private readonly http = inject(HttpClient);
  /** What to say of a business just registered, on its own page. */
  registered: { ready: boolean; name: string } | null = null;

  all(): Promise<Summary[]> {
    return firstValueFrom(this.http.get<Summary[]>('/api/businesses'));
  }

  one(id: string): Promise<Business> {
    return firstValueFrom(this.http.get<Business>(`/api/businesses/${id}`));
  }

  /** A new business: refused when another has its slug. */
  register(id: string, input: BusinessInput): Promise<Business> {
    return firstValueFrom(this.http.post<Business>('/api/businesses', { id, ...input }));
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

  /** told: false when the invitation did not leave, absent when they had an account already. */
  addOwner(id: string, input: OwnerInput): Promise<{ business: Business; told?: boolean }> {
    return firstValueFrom(this.http.post<{ business: Business; told?: boolean }>(`/api/businesses/${id}/owners`, input));
  }

  removeOwner(id: string, person: string): Promise<Business> {
    return firstValueFrom(this.http.delete<Business>(`/api/businesses/${id}/owners/${person}`));
  }

  /** {@code told}: false when the e-mail did not leave. */
  resetSecondFactor(id: string, person: string): Promise<{ told: boolean }> {
    return firstValueFrom(this.http.delete<{ told: boolean }>(`/api/businesses/${id}/people/${person}/second-factor`));
  }

  inviteAgain(id: string, person: string): Promise<void> {
    return firstValueFrom(this.http.post<void>(`/api/businesses/${id}/owners/${person}/invitation`, {}));
  }
}
