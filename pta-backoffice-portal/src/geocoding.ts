import type { Router } from 'express';
import { log, type MapSettings, problem, text } from '@pta/portal-kit';
import type { Json } from './services.ts';

/** A place an address may be, as the geocoder names it. */
export interface Place {
  label: string;
  latitude: number;
  longitude: number;
}

const UNAVAILABLE = 'Addresses cannot be looked up at the moment: place the pin by hand.';
const KEPT = 500;
const WAITING = 5;

/**
 * Looks addresses up with Nominatim (OpenStreetMap's, or a provider answering the same way), within the usage policy of
 * OpenStreetMap's own (https://operations.osmfoundation.org/policies/nominatim/): asked by the server, which says what it
 * is; one request a second at most, whoever asks; the answers kept. It is for someone pressing a button: never as they
 * type, nor for many addresses at once. The pace is this server's: with several, a provider allowing more is needed.
 */
export class Geocoder {
  private readonly kept = new Map<string, Place[]>();
  private queue: Promise<unknown> = Promise.resolve();
  private waiting = 0;
  private last = -Infinity;

  constructor(private readonly url: string, private readonly interval = 1000, private readonly timeout = 5000) {}

  async find(address: string, language: string): Promise<Place[]> {
    const key = `${language} ${address.toLowerCase()}`;
    const known = this.kept.get(key);
    if (known) return known;
    if (this.waiting >= WAITING) throw problem(503, UNAVAILABLE);
    this.waiting++;
    const answer = this.queue.then(async () => {
      // asked by someone else meanwhile
      const found = this.kept.get(key);
      if (found) return found;
      const pause = this.last + this.interval - performance.now();
      if (pause > 0) await new Promise((r) => setTimeout(r, pause));
      this.last = performance.now();
      const places = await this.ask(address, language);
      if (this.kept.size >= KEPT) this.kept.delete(this.kept.keys().next().value!);
      this.kept.set(key, places);
      return places;
    }).finally(() => this.waiting--);
    this.queue = answer.catch(() => undefined);
    return answer;
  }

  private async ask(address: string, language: string): Promise<Place[]> {
    const url = new URL(this.url);
    for (const [name, value] of Object.entries({ q: address, format: 'jsonv2', limit: '5' })) url.searchParams.set(name, value);
    try {
      const response = await fetch(url, {
        headers: { 'User-Agent': 'pt-agency-backoffice', 'Accept-Language': language, Accept: 'application/json' },
        signal: AbortSignal.timeout(this.timeout),
      });
      // some providers answer 404 for an address they do not know
      if (response.status === 404) return [];
      if (!response.ok) throw new Error(`it answered ${response.status}`);
      return ((await response.json()) as Json[])
        .map((p) => ({ label: String(p.display_name), latitude: Number(p.lat), longitude: Number(p.lon) }))
        .filter((p) => Math.abs(p.latitude) <= 90 && Math.abs(p.longitude) <= 180);
    } catch (failure) {
      // without the address asked, which may hold the provider's key
      log.warn(`the geocoder ${url.host} failed: ${failure instanceof Error ? failure.message : failure}`);
      throw problem(502, UNAVAILABLE);
    }
  }
}

/** What the venues' map is drawn with, and the places an address may be. */
export function mapRoutes(api: Router, map: MapSettings, geocoder: Geocoder | undefined): void {
  api.get('/map', (_req, res) => {
    res.json({ ...map, search: geocoder !== undefined });
  });
  api.get('/geocode', async (req, res) => {
    const address = text(req.query.q)?.trim().replace(/\s+/g, ' ');
    if (!address || address.length > 300) throw problem(400, 'An address is required.');
    if (!geocoder) throw problem(404, 'Addresses are not looked up here.');
    const language = text(req.query.lang);
    res.json(await geocoder.find(address, language && /^[a-z]{2}$/.test(language) ? language : 'en'));
  });
}
