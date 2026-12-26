import { randomUUID } from 'node:crypto';
import type { Router } from 'express';
import { bodyText, problem, relayDetail, uuid } from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The venues are temporarily unavailable.';

function checked(body: unknown): Json {
  const b = (body ?? {}) as Json;
  const text = (value: unknown) => bodyText(value)?.trim() || null;
  const venue = { name: text(b.name), address: text(b.address), accessNotes: text(b.accessNotes), mapUrl: text(b.mapUrl) };
  if (!venue.name) throw problem(400, "The venue's name is required.");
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
