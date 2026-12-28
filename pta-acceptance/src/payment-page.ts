import type { IncomingMessage, ServerResponse } from 'node:http';

/** Where pta-invoicing's examples send who goes to pay: an address that exists nowhere else, answered here. */
export const PAYMENT_HOST = 'payment.test';

/** The payment provider's page, as short as can be: it is paid, or left, and leads back to the portal. */
export function paymentPage(req: IncomingMessage, res: ServerResponse): void {
  const asked = new URL(req.url ?? '/', `http://${PAYMENT_HOST}`).searchParams;
  const link = (to: string, text: string) => `<p><a href="${(asked.get(to) ?? '').replaceAll('&', '&amp;').replaceAll('"', '&quot;')}">${text}</a></p>`;
  res.setHeader('Content-Type', 'text/html; charset=utf-8');
  res.end(`<!doctype html><html lang="en"><title>Payment</title><h1>Secure payment</h1>${link('success', 'Pay')}${link('cancel', 'Back')}</html>`);
}
