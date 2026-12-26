import { randomUUID } from 'node:crypto';
import type { Router } from 'express';
import { bodyNumber, bodyText, problem, relayDetail, uuid } from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The venues are temporarily unavailable.';

/** Where the venue is on the map, in degrees; null when it is not placed. */
function position(value: unknown): Json | null {
  if (value === undefined || value === null) return null;
  if (typeof value !== 'object') throw problem(400, 'The position is not valid.');
  const { latitude, longitude } = value as Json;
  const at = { latitude: bodyNumber(latitude), longitude: bodyNumber(longitude) };
  if (at.latitude === undefined && at.longitude === undefined) return null;
  if (at.latitude === undefined || at.longitude === undefined || Math.abs(at.latitude) > 90 || Math.abs(at.longitude) > 180) {
    throw problem(400, 'A position needs a latitude (-90 to 90) and a longitude (-180 to 180).');
  }
  return at;
}

function checked(body: unknown): Json {
  const b = (body ?? {}) as Json;
  const text = (value: unknown) => bodyText(value)?.trim() || null;
  const venue = { name: text(b.name), address: text(b.address), accessNotes: text(b.accessNotes), mapUrl: text(b.mapUrl),
    position: position(b.position), country: text(b.country) };
  if (!venue.name) throw problem(400, "The venue's name is required.");
  if (venue.country && !/^[A-Z]{2}$/.test(venue.country)) throw problem(400, 'The country is not valid.');
  // shown as a link to the participants
  if (venue.mapUrl && !(URL.canParse(venue.mapUrl) && ['https:', 'http:'].includes(new URL(venue.mapUrl).protocol))) {
    throw problem(400, "The map's link must be a web address (https://…).");
  }
  return venue;
}

/** Where the business's sessions take place (pta-booking's venues), by name: list, add, change, remove. */
export function venueRoutes(api: Router, services: Services): void {
  const booking = services.booking;
  const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

  api.get('/venues', async (req, res) => {
    res.json(await booking.get('/venues', inBusiness(req)).catch(relay));
  });
  api.post('/venues', async (req, res) => {
    const body = checked(req.body);
    res.status(201).json(await booking.put(`/venues/${randomUUID()}`, inBusiness(req, { body })).catch(relay));
  });
  api.put('/venues/:id', async (req, res) => {
    const id = uuid(req.params.id);
    const body = checked(req.body);
    // pta-booking registers an unknown id: only change one that exists
    await booking.get(`/venues/${id}`, inBusiness(req)).catch(relay);
    res.json(await booking.put(`/venues/${id}`, inBusiness(req, { body })).catch(relay));
  });
  api.delete('/venues/:id', async (req, res) => {
    const id = uuid(req.params.id);
    await booking.delete(`/venues/${id}`, inBusiness(req)).catch(relay);
    res.status(204).end();
  });
}
