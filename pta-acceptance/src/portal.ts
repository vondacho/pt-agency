import type { Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import type { RequestListener } from 'node:http';
import { createServer } from 'node:http';
import { type Actor, type Cast, configure, Duration, TakeNotes } from '@serenity-js/core';
import { BrowseTheWebWithPlaywright } from '@serenity-js/playwright';
import { type Browser, chromium } from 'playwright-core';

/** What each person's browser is: PTA_DEVICE (bin/acceptance.mjs). */
const DEVICES = {
  computer: { viewport: { width: 1280, height: 900 } },
  phone: { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true },
};

/** A portal's own server and pages, with a browser for each person of the scenarios, who is signed in already. */
export class Portal implements Cast {
  private constructor(
    private readonly server: Server,
    private readonly browser: Browser,
    private readonly signedIn: (person: string) => string,
  ) {}

  /** @param signedIn the session cookie (name=value) of the person */
  static async open(app: RequestListener, signedIn: (person: string) => string): Promise<Portal> {
    const server = createServer(app);
    await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
    // PTA_CHROMIUM: a browser already there, instead of the one `npx playwright-core install chromium` gets
    const portal = new Portal(server, await chromium.launch({ executablePath: process.env.PTA_CHROMIUM || undefined }), signedIn);
    configure({ actors: portal, crew: [], interactionTimeout: Duration.ofSeconds(10) });
    return portal;
  }

  prepare(actor: Actor): Actor {
    const { port } = this.server.address() as AddressInfo;
    const cookie = this.signedIn(actor.name);
    const cut = cookie.indexOf('=');
    return actor.whoCan(TakeNotes.usingAnEmptyNotepad(), BrowseTheWebWithPlaywright.using(this.browser, {
      ...DEVICES[(process.env.PTA_DEVICE ?? 'computer') as keyof typeof DEVICES],
      baseURL: `http://localhost:${port}`,
      locale: 'en',
      timezoneId: 'UTC',
      storageState: {
        cookies: [{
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
