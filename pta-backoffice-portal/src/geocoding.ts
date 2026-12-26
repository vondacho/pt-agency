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

/** The countries whose addresses it knows. */
const SEARCHED = ['CH', 'LI'];
const LANGUAGES = new Set(['de', 'fr', 'it', 'en']);

/**
 * Looks addresses up with GeoAdmin's search (https://docs.geo.admin.ch/access-data/search.html), free and without a key,
 * for fair use, some 20 requests a minute on average: asked by the server, which says what it is; one request a second at
 * most, whoever asks; the answers kept. It is for someone pressing a button: never as they type, nor for many addresses
 * at once. The pace is this server's.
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
    // words, without what separates them
    const searchText = address.replace(/[\s,;]+/g, ' ').trim();
    for (const [name, value] of Object.entries({ searchText, type: 'locations', origins: 'address,zipcode', sr: '4326', limit: '5', lang: language })) {
      url.searchParams.set(name, value);
    }
    try {
      const response = await fetch(url, {
        headers: { 'User-Agent': 'pt-agency-backoffice', Accept: 'application/json' },
        signal: AbortSignal.timeout(this.timeout),
      });
      if (!response.ok) throw new Error(`it answered ${response.status}`);
      return ((await response.json()) as Json).results
        .map(({ attrs }: Json) => ({ label: plain(attrs.label), latitude: Number(attrs.lat), longitude: Number(attrs.lon) }))
        .filter((p: Place) => Math.abs(p.latitude) <= 90 && Math.abs(p.longitude) <= 180);
    } catch (failure) {
      // without the address asked
      log.warn(`the geocoder ${url.host} failed: ${failure instanceof Error ? failure.message : failure}`);
      throw problem(502, UNAVAILABLE);
    }
  }
}

/** "Rue du Lac 12 <b>1003 Lausanne</b>": the label without its tags. */
function plain(label: unknown): string {
  return String(label).replace(/<[^>]*>/g, '').replace(/\s+/g, ' ').trim();
}

/** What the venues' map is drawn with, and the places an address may be. */
export function mapRoutes(api: Router, map: MapSettings, geocoder: Geocoder): void {
  api.get('/map', (_req, res) => {
    res.json({ ...map, searched: SEARCHED });
  });
  api.get('/geocode', async (req, res) => {
    const address = text(req.query.q)?.trim().replace(/\s+/g, ' ');
    if (!address || address.length > 300) throw problem(400, 'An address is required.');
    const language = text(req.query.lang) ?? '';
    res.json(await geocoder.find(address, LANGUAGES.has(language) ? language : 'en'));
  });
}
