import type { IncomingMessage, RequestListener, ServerResponse } from 'node:http';

/** Someone who may have an account at the identity provider, and the client they are here, once known. */
export interface Person {
  email: string;
  lastName: string;
  /** their client's id at pta-customer; none: not linked yet */
  client?: string;
  unconfirmed?: boolean;
}

/**
 * The identity provider, as short as can be: one page where people say who they are, instead of its sign-in and sign-up.
 * Its own session stays, as the real one's: signing in again asks nothing. And it keeps which client an account is.
 */
export class Accounts {
  private readonly links = new Map<string, string>();
  private readonly signedOut = new Set<string>();
  /** the one the site last told the business that who is signed in uses */
  language?: string;

  constructor(private readonly people: Record<string, Person>) {}

  /** They have an account, but are not signed in on this browser: to say before they do anything. */
  signOut(person: string): void {
    this.signedOut.add(person);
  }

  /** The scenario is over: nobody was linked, everybody is signed in again. */
  forget(): void {
    this.links.clear();
    this.signedOut.clear();
    this.language = undefined;
  }

  /** Whether the scenario finds them signed in: the clients are, unless said otherwise. */
  isSignedIn(person: string): boolean {
    return this.people[person]?.client !== undefined && !this.signedOut.has(person);
  }

  clientOf(person: string): string | undefined {
    return this.links.get(person) ?? this.people[person]?.client;
  }

  /** What the identity provider says of them. */
  claims(person: string): Record<string, unknown> {
    const { email, lastName, unconfirmed } = this.people[person];
    return { sub: person, preferred_username: email, given_name: person, family_name: lastName, email, email_verified: !unconfirmed };
  }

  /** The accounts linked to a client, and linking one (ZitadelAccounts). */
  async linkedTo(_business: string, client: string) {
    return [...this.links].filter(([, linked]) => linked === client).map(([person]) => ({ userId: person }));
  }

  async link(_business: string, account: string, client: string): Promise<void> {
    this.links.set(account, client);
  }

  /** The portal, whose {@code /login} is played here. */
  before(portal: RequestListener, cookieOf: (person: string) => string): RequestListener {
    return (req: IncomingMessage, res: ServerResponse) => {
      const url = new URL(req.url ?? '/', 'http://localhost');
      if (url.pathname === '/api/me/language') {
        res.on('finish', () => {
          if (res.statusCode === 204) this.language = (req as IncomingMessage & { body: { language: string } }).body.language;
        });
      }
      if (url.pathname !== '/login') return portal(req, res);
      const person = url.searchParams.get('as') ?? /(?:^|; )played_idp=(\w+)/.exec(req.headers.cookie ?? '')?.[1];
      if (person === undefined || !Object.hasOwn(this.people, person)) {
        res.setHeader('Content-Type', 'text/html; charset=utf-8');
        return void res.end(`<!doctype html><html lang="en"><title>Sign in</title><h1>Who are you?</h1>${Object.keys(this.people)
          .map((name) => `<p><a href="/login?as=${name}">${name}</a></p>`).join('')}</html>`);
      }
      res.writeHead(302, { Location: '/', 'Set-Cookie': [`played_idp=${person}; Path=/; HttpOnly`, `${cookieOf(person)}; Path=/; HttpOnly`] });
      res.end();
    };
  }
}
