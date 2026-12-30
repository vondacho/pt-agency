import type { Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import type { RequestListener } from 'node:http';
import { createServer } from 'node:http';
import { type Actor, type Cast, configure, Duration, TakeNotes } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright } from '@serenity-js/playwright';
import { type Browser, chromium } from 'playwright-core';
import { listening } from './refusals.ts';
import { ELSEWHERE_HOST, elsewhere, MAP_HOST, mapTile } from './other-sites.ts';
import { PAYMENT_HOST, paymentPage } from './payment-page.ts';

/** A portal's server, and the session cookie (name=value) of each person of the scenarios; none: a visitor. */
export interface Played {
  app: RequestListener;
  signedIn: (person: string) => string | undefined;
}

/** What each person's browser is: PTA_DEVICE (bin/acceptance.mjs). */
const DEVICES = {
  computer: { viewport: { width: 1280, height: 900 } },
  phone: { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true },
};

/**
 * A portal's own server and pages, with a browser for each person of the scenarios, who is signed in already, or a
 * visitor. Browsers reach nothing but the portal, and the payment page, map server and other site played with it.
 */
export class Portal implements Cast {
  private readonly languages = new Map<string, string>();

  private constructor(
    private readonly server: Server,
    private readonly browser: Browser,
    private readonly signedIn: (person: string) => string | undefined,
  ) {}

  /** @param build the portal, told the address its users reach it at */
  static async open(build: (address: string) => Played): Promise<Portal> {
    const server = createServer();
    await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
    const { port } = server.address() as AddressInfo;
    const { app, signedIn } = build(`http://localhost:${port}`);
    server.on('request', (req, res) => {
      switch (req.headers.host) {
        case PAYMENT_HOST: return paymentPage(req, res);
        case MAP_HOST: return mapTile(req, res);
        case ELSEWHERE_HOST: return elsewhere(req, res);
        default: return app(req, res);
      }
    });
    // PTA_CHROMIUM: a browser already there, instead of the one `npx playwright-core install chromium` gets
    const played = [PAYMENT_HOST, MAP_HOST, ELSEWHERE_HOST].map((host) => `MAP ${host}:80 127.0.0.1:${port}`).join(', ');
    const browser = await chromium.launch({
      executablePath: process.env.PTA_CHROMIUM || undefined,
      args: ['--no-proxy-server', `--host-resolver-rules=${played}, MAP * ~NOTFOUND, EXCLUDE localhost`],
    });
    const portal = new Portal(server, listening(browser), signedIn);
    configure({ actors: portal, crew: [], interactionTimeout: Duration.ofSeconds(10) });
    return portal;
  }

  /** The language of the person's browser in this scenario (English otherwise): to say before they do anything. */
  speaks(person: string, language: string): void {
    this.languages.set(person, language);
  }

  /** The scenario is over: everybody speaks English again. */
  forget(): void {
    this.languages.clear();
  }

  prepare(actor: Actor): Actor {
    const { port } = this.server.address() as AddressInfo;
    const cookie = this.signedIn(actor.name);
    const cut = cookie?.indexOf('=') ?? 0;
    return actor.whoCan(TakeNotes.usingAnEmptyNotepad(), BrowseTheWebWithPlaywright.using(this.browser, {
      ...DEVICES[(process.env.PTA_DEVICE ?? 'computer') as keyof typeof DEVICES],
      baseURL: `http://localhost:${port}`,
      locale: this.languages.get(actor.name) ?? 'en',
      timezoneId: 'UTC',
      storageState: {
        cookies: cookie === undefined ? [] : [{
          name: cookie.slice(0, cut), value: cookie.slice(cut + 1), domain: 'localhost', path: '/', expires: -1,
          httpOnly: true, secure: false, sameSite: 'Lax',
        }],
        origins: [],
      },
    }));
  }

  async close(): Promise<void> {
    await this.browser.close();
    this.server.closeAllConnections();
    await new Promise((resolve) => this.server.close(resolve));
  }
}
