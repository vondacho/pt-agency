import type { Request, Response, Router } from 'express';
import {
  bodyText, claim, displayName, isStatus, problem, type Service, type SignIn, tenantOf, uuid,
} from '@pta/portal-kit';
import { isFormer } from './agenda.ts';
import { relayCoded } from './refusals.ts';

type Json = Record<string, any>;

const UNAVAILABLE = 'The invitations are temporarily unavailable.';
const relay = (f: unknown) => { throw relayCoded(f, UNAVAILABLE); };

/** The invitations of new clients a coach sends by e-mail, for the business of the host: their own only. */
export function invitationRoutes(api: Router, signIn: SignIn, customers: Service): void {
  const user = async (req: Request, res: Response) => (await signIn.user(req, res))!;

  /** Why nobody can invite, if so, how many more people they may invite this year, and those they sent, the latest first. */
  api.get('/invitations', async (req, res) => {
    const tenant = tenantOf(req);
    const inviter = (await user(req, res)).sub;
    const [settings, sent, left] = await Promise.all([
      customers.get<Json>('/invitation-settings', { tenant }),
      customers.get<Json[]>('/invitations', { tenant, query: { inviter } }),
      // not known: the page does without, the limit is the service's to keep
      customers.get<Json>('/invitations/left', { tenant, query: { kind: 'COACH', inviter } }).catch(() => ({})),
    ]).catch(relay) as [Json, Json[], Json];
    // who registered then closed their account is nobody any more to a coach
    const former = new Set((await Promise.all(sent.filter((i) => i.customer).map((i) => customers.get<Json>(`/customers/${i.customer}`, { tenant })
      .then((c) => (isFormer(c) ? i.id : null), () => null)))).filter((id) => id != null));
    res.json({
      obstacle: settings.obstacle ?? null, left: left.left,
      sent: sent.map((i) => ({
        id: i.id, address: former.has(i.id) ? null : i.address ?? null, language: i.language, sentAt: i.sentAt, expiresAt: i.expiresAt, state: i.state,
        customer: former.has(i.id) ? null : i.customerName ?? null, ...(former.has(i.id) ? { former: true } : {}),
      })),
    });
  });

  /** Sends one in the coach's name; to an address with an open one, it replaces it. */
  api.post('/invitations', async (req, res) => {
    const address = bodyText(req.body?.address)?.trim();
    if (!address) throw problem(400, 'Please give an e-mail address.', 'InvalidAddress');
    const me = await user(req, res);
    const inviter = { kind: 'COACH', id: me.sub, name: claim(me, 'given_name') ?? displayName(me) };
    const body = { address, language: bodyText(req.body.language), inviter };
    const sent = await customers.post<Json>('/invitations', { tenant: tenantOf(req), body }).catch((f) => {
      if (isStatus(f, 400)) throw problem(400, 'This is not a valid e-mail address.', 'InvalidAddress');
      return relay(f);
    }) as Json;
    res.status(201).json({ id: sent.id, address: sent.address, expiresAt: sent.expiresAt });
  });

  /** One of theirs: its link no longer works. */
  api.delete('/invitations/:id', async (req, res) => {
    const inviter = (await user(req, res)).sub;
    await customers.delete(`/invitations/${uuid(req.params.id)}`, { tenant: tenantOf(req), query: { inviter } }).catch(relay);
    res.status(204).end();
  });
}
