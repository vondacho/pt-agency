import type { RequestHandler, Router } from 'express';
import { problem, relayDetail, uuid } from '@pta/portal-kit';
import type { FormerClients } from './former.ts';
import { articleNames, inBusiness, type Json, type Services } from './services.ts';

const UNAVAILABLE = 'The rewards are temporarily unavailable.';
const relay = (f: unknown) => { throw relayDetail(f, UNAVAILABLE); };

/** What clients get for the new clients they bring: shown to the staff, the owner's to decide. */
export function rewardRoutes(api: Router, services: Services, ownerOnly: RequestHandler, former: FormerClients): void {
  const customers = services.customer;

  /** The latest first: who got what, for whom. */
  api.get('/rewards', async (req, res) => {
    const earned = await customers.get<Json[]>('/rewards', inBusiness(req)).catch(relay);
    const names = earned.some((r) => r.kind === 'SESSION' && r.article) ? await articleNames(services, req) : new Map<string, string>();
    const gone = earned.length ? await former.ids(req, res).catch(relay) as Set<string> : new Set<string>();
    const person = (id: string, name: string | null) => (gone.has(id) ? { id, name: null, former: true } : name ? { id, name } : null);
    res.json(earned.map((r) => ({
      id: r.id, source: r.source, kind: r.kind, amount: r.amount, article: r.articleName ?? names.get(r.article) ?? null,
      earnedAt: r.earnedAt, state: r.state, chooseBefore: r.chooseBefore ?? null, from: r.from ?? null, to: r.to ?? null,
      client: person(r.client, r.clientName), friend: person(r.friend, r.friendName),
    })));
  });

  api.get('/reward-settings', async (req, res) => {
    res.json(settings(await customers.get<Json>('/reward-settings', inBusiness(req)).catch(relay)));
  });

  /** {@code forGifts}: for each subscription its months, for each pass its sessions; one left out brings nothing. */
  api.put('/reward-settings', ownerOnly, async (req, res) => {
    const input = (req.body ?? {}) as Json;
    const wanted = input.forGifts ?? {};
    if (typeof wanted !== 'object' || Array.isArray(wanted)) throw problem(400, 'The request is not valid.');
    const forGifts = Object.fromEntries(Object.entries(wanted).map(([article, amount]) => {
      if (!Number.isInteger(amount) || (amount as number) < 1) throw problem(400, 'Please give a whole number of months or sessions.');
      return [uuid(article), amount];
    }));
    const body = { forInvitations: input.forInvitations === true, forGifts };
    res.json(settings(await customers.put<Json>('/reward-settings', inBusiness(req, { body })).catch(relay)));
  });
}

const settings = (s: Json) => ({ forInvitations: s.forInvitations === true, forGifts: s.forGifts ?? {} });
