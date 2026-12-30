import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import { text } from 'node:stream/consumers';
import { ServicesPlayed } from '@pta/acceptance';

const PORT = 8095;
/** Where pta-invoicing finds Stripe in the journeys (PTA_STRIPE_API_URL). */
export const STRIPE_URL = `http://localhost:${PORT}`;

const STYLE = `body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: #eceff5; color: #17191d; font: 18px/1.5 system-ui, sans-serif; }
  main { width: 380px; padding: 40px; background: #fff; border-radius: 16px; box-shadow: 0 12px 40px #1c234026; text-align: center; }
  h1 { margin: 16px 0 28px; font-size: 28px; } .note { margin: 0; color: #8a4f00; background: #fdf1de; border-radius: 8px; padding: 6px; font-size: 16px; }
  button { width: 100%; padding: 14px; border: 0; border-radius: 10px; background: #2f5bd3; color: #fff; font: 600 18px system-ui, sans-serif; } a { color: #5c6370; }`;

/**
 * Stripe, for the journeys: its API played by Microcks from the files of pta-invoicing's own scenarios
 * (src/test/resources/stripe), and its payment page, as short as can be, "Pay" and "Back". The real one is checked apart
 * (StripeItselfTest): Stripe does not let its page be driven by tests.
 */
export class StripePlayed {
  /** where each checkout leads back to */
  private readonly checkouts = new Map<string, { success: string; cancel: string }>();

  private constructor(private readonly server: Server, private readonly played: ServicesPlayed) {}

  static async start(): Promise<StripePlayed> {
    const played = await ServicesPlayed.startFrom('pta-invoicing/src/test/resources/stripe');
    const server = createServer();
    const stripe = new StripePlayed(server, played);
    server.on('request', (req, res) => {
      stripe.answer(req, res).catch((failure) => {
        res.statusCode = 500;
        res.end(String(failure));
      });
    });
    await new Promise<void>((resolve, reject) => {
      server.once('error', reject);
      server.listen(PORT, resolve);
    });
    return stripe;
  }

  async stop(): Promise<void> {
    this.server.closeAllConnections();
    await new Promise((resolve) => this.server.close(resolve));
    await this.played.stop();
  }

  private async answer(req: IncomingMessage, res: ServerResponse): Promise<void> {
    const asked = new URL(req.url ?? '/', STRIPE_URL);
    const checkout = /^\/c\/pay\/([^/]+)$/.exec(asked.pathname)?.[1];
    if (checkout) return this.page(checkout, req, res);
    const body = await text(req);
    const { status, json } = await this.ask(req.method!, asked.pathname + asked.search, body, req.headers);
    if (req.method === 'POST' && asked.pathname === '/v1/checkout/sessions' && status === 200) {
      const form = new URLSearchParams(body);
      const back = (to: string) => (form.get(to) ?? '').replaceAll('{CHECKOUT_SESSION_ID}', json.id);
      this.checkouts.set(json.id, { success: back('success_url'), cancel: back('cancel_url') });
      json.url = `${STRIPE_URL}/c/pay/${json.id}`;
    }
    res.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(json));
  }

  private async page(id: string, req: IncomingMessage, res: ServerResponse): Promise<void> {
    const checkout = this.checkouts.get(id);
    if (!checkout) {
      res.writeHead(404).end('No such checkout');
    } else if (req.method === 'POST') {
      await this.ask('POST', `/c/pay/${id}?by=card`, '', {});
      res.writeHead(303, { Location: checkout.success }).end();
    } else {
      const cancel = checkout.cancel.replaceAll('&', '&amp;').replaceAll('"', '&quot;');
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }).end(`<!doctype html><html lang="en"><title>Payment</title><style>${STYLE}</style>`
        + `<main><p class="note">Simulated: no money moves</p><h1>Secure payment</h1><form method="post"><button>Pay</button></form><p><a href="${cancel}">Back</a></p></main></html>`);
    }
  }

  private async ask(method: string, path: string, body: string, headers: IncomingMessage['headers']): Promise<{ status: number; json: any }> {
    const kept = Object.fromEntries(['content-type', 'authorization', 'idempotency-key', 'stripe-account']
      .flatMap((name) => (typeof headers[name] === 'string' ? [[name, headers[name]]] : [])));
    const answer = await fetch(this.played.url('Stripe API') + path, { method, headers: kept, body: method === 'GET' ? undefined : body });
    const said = await answer.text();
    try {
      return { status: answer.status, json: said ? JSON.parse(said) : {} };
    } catch {
      // Microcks' own words, e.g. that no example answers this
      throw new Error(`Stripe, played, answered ${answer.status} to ${method} ${path}: ${said}`);
    }
  }
}
