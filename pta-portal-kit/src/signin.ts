import type { NextFunction, Request, RequestHandler, Response, Router } from 'express';
import * as client from 'openid-client';
import { log } from './log.ts';
import { MEMBERSHIPS_CLAIM, platformRoles } from './memberships.ts';
import { problem } from './problems.ts';
import { clearChunks, readChunked, SessionCodec, writeChunked } from './session.ts';
import { originOf } from './tenant.ts';

const SESSION = 'pta_session';
const PENDING = 'pta_signin';
/** the language the SPA asks the sign-in pages in */
const FORWARDED = ['ui_locales'];
/**
 * What the portal asks for: the profile, refresh tokens, the account's metadata (e.g. its participants) and its roles
 * in the platform's project (granted to it, in the tokens by the project's setting).
 */
const SCOPES = ['openid', 'profile', 'email', 'offline_access', 'urn:zitadel:iam:user:metadata'];

export interface SignInOptions {
  /** the identity provider's URL (the issuer), e.g. http://localhost:8180 */
  issuer: string;
  clientId: string;
  clientSecret: string;
  /** what the session cookie is sealed with; the client secret when none */
  sessionSecret?: string;
  /** a portal behind sign-in opens only with a second factor: see {@link SignIn.required} */
  secondFactor?: boolean;
  /** cookies only over HTTPS (production) */
  secureCookies: boolean;
}

/** Who is signed in: the ID token's claims and their platform roles (those of no business, e.g. operator). */
export interface User {
  sub: string;
  claims: Record<string, unknown>;
  roles: string[];
  /** whether they gave a second factor when they signed in, not only their password */
  secondFactor: boolean;
}

interface Session {
  idToken: string;
  refreshToken?: string;
  /** when the access token expires, in epoch milliseconds: then the tokens are refreshed */
  expiresAt: number;
  roles: string[];
  /** a second factor was given: kept when the tokens are refreshed, whatever the new ones say of it */
  secondFactor?: boolean;
  /** they signed in once more for want of a second factor: if it is still missing, asking again would never end */
  askedAgain?: boolean;
}

interface Pending {
  state: string;
  nonce: string;
  verifier: string;
  returnTo: string;
  at: number;
  /** for want of a second factor */
  again?: boolean;
}

/**
 * The portal's sign-in with the platform's identity provider (OpenID Connect, authorization code with PKCE, as a
 * confidential client). The session lives in an HttpOnly cookie, sealed: tokens never reach the browser's scripts.
 * {@code /login} signs in (and is where the identity provider sends the user back), {@code /logout} signs out there
 * too. The tokens are refreshed when the access token has expired; a session the identity provider ended is gone.
 */
export class SignIn {
  readonly codec: SessionCodec;
  /** refresh token → the tokens asked with it, for the requests which still carry it */
  private readonly refreshing = new Map<string, Promise<client.TokenEndpointResponse>>();
  private configuration?: Promise<client.Configuration>;
  private readonly users = new WeakMap<Request, Promise<User | undefined>>();

  constructor(readonly options: SignInOptions) {
    this.codec = new SessionCodec(options.sessionSecret || options.clientSecret);
  }

  /** The identity provider's configuration, discovered once (again after a failure). */
  config(): Promise<client.Configuration> {
    if (!this.configuration) {
      const issuer = new URL(this.options.issuer);
      const found = client.discovery(issuer, this.options.clientId, this.options.clientSecret, undefined,
        issuer.protocol === 'http:' ? { execute: [client.allowInsecureRequests] } : undefined);
      found.catch((failure) => {
        log.warn(`identity provider unavailable: ${String(failure)}`);
        if (this.configuration === found) this.configuration = undefined;
      });
      this.configuration = found;
    }
    return this.configuration;
  }

  /** The signed-in user of the request; undefined when anonymous or the session ended. Asked once per request. */
  user(req: Request, res: Response): Promise<User | undefined> {
    let user = this.users.get(req);
    if (!user) {
      user = this.current(req, res);
      this.users.set(req, user);
    }
    return user;
  }

  /** {@code GET /login} and {@code GET /logout}. */
  routes(router: Router): void {
    router.get('/login', (req, res, next) => this.login(req, res).catch(next));
    router.get('/logout', (req, res, next) => this.logout(req, res).catch(next));
  }

  /**
   * Everything behind sign-in (a staff portal): a page asked for anonymously starts the sign-in, back to that page
   * afterwards; an API call answers 401.
   *
   * With {@code secondFactor}, a password alone is not enough. The sign-in pages ask for the second factor themselves;
   * this is the other lock, for a session which did not pass there: started before, or on the customers' site. It signs in
   * once more, and then says what is missing. A demonstration business, whose accounts are lent, asks for none.
   */
  required(): RequestHandler {
    return (req: Request, res: Response, next: NextFunction) => {
      this.user(req, res)
        .then((user) => {
          const enough = !this.options.secondFactor || user?.secondFactor || req.pta?.business?.tenant.demo === true;
          if (user && enough) return next();
          if (req.path.startsWith('/api/') || req.path === '/api' || req.method !== 'GET') {
            return next(problem(401, 'Please sign in.'));
          }
          if (user && this.read(req)?.askedAgain) return withoutSecondFactor(req, res);
          return this.start(req, res, req.originalUrl, user !== undefined);
        })
        .catch(next);
    };
  }

  /**
   * {@code GET /second-factor}: where anybody sees to their own second factor, on the sign-in site, which then leads back
   * to this portal.
   */
  secondFactorPage(portal: string, business: (req: Request) => string | undefined): RequestHandler {
    return (req, res) => {
      const page = new URL(`${this.options.issuer.replace(/\/+$/, '')}/ui/v2/login/second-factor`);
      const slug = business(req);
      if (slug) page.searchParams.set('business', slug);
      page.searchParams.set('portal', portal);
      res.redirect(page.href);
    };
  }

  /** Ends the portal's own session (the identity provider's stays): the next sign-in is silent. */
  endLocal(req: Request, res: Response): void {
    clearChunks(req, res, SESSION, { secure: this.options.secureCookies });
  }

  /** Sends the browser to the identity provider, back to {@code returnTo} once signed in. */
  async start(req: Request, res: Response, returnTo: string, again = false): Promise<void> {
    let config: client.Configuration;
    try {
      config = await this.config();
    } catch {
      res.status(503).type('text/plain').send('Signing in is temporarily unavailable. Please try again later.');
      return;
    }
    const pending: Pending = {
      state: client.randomState(),
      nonce: client.randomNonce(),
      verifier: client.randomPKCECodeVerifier(),
      returnTo: local(returnTo),
      at: Date.now(),
      ...(again ? { again } : {}),
    };
    const parameters: Record<string, string> = {
      // its host names the business whose pages the sign-in shows
      redirect_uri: `${originOf(req)}/login`,
      scope: SCOPES.join(' '),
      code_challenge: await client.calculatePKCECodeChallenge(pending.verifier),
      code_challenge_method: 'S256',
      state: pending.state,
      nonce: pending.nonce,
    };
    for (const name of FORWARDED) {
      const value = req.query[name];
      if (typeof value === 'string' && value) parameters[name] = value;
    }
    res.cookie(PENDING, this.codec.seal(pending), {
      httpOnly: true, sameSite: 'lax', secure: this.options.secureCookies, path: '/login', maxAge: 10 * 60 * 1000,
    });
    res.redirect(client.buildAuthorizationUrl(config, parameters).href);
  }

  private async login(req: Request, res: Response): Promise<void> {
    if (req.query.code !== undefined || req.query.error !== undefined) return this.callback(req, res);
    if (await this.user(req, res)) return res.redirect('/');
    return this.start(req, res, '/');
  }

  /** The identity provider sends the user back: the code becomes the session. */
  private async callback(req: Request, res: Response): Promise<void> {
    const pending = this.codec.open<Pending>(readChunked(req, PENDING));
    res.clearCookie(PENDING, { httpOnly: true, sameSite: 'lax', secure: this.options.secureCookies, path: '/login' });
    if (!pending || Date.now() - pending.at > 10 * 60 * 1000 || req.query.state !== pending.state) {
      return failed(res, 'the sign-in was not started here or took too long');
    }
    if (req.query.error !== undefined) return failed(res, `the identity provider answered ${String(req.query.error)}`);
    try {
      const config = await this.config();
      const tokens = await client.authorizationCodeGrant(config, new URL(`${originOf(req)}${req.originalUrl}`), {
        pkceCodeVerifier: pending.verifier,
        expectedState: pending.state,
        expectedNonce: pending.nonce,
        idTokenExpected: true,
      });
      this.write(req, res, { ...this.sessionOf(tokens), ...(pending.again ? { askedAgain: true } : {}) });
      res.redirect(pending.returnTo);
    } catch (failure) {
      return failed(res, String(failure));
    }
  }

  private async logout(req: Request, res: Response): Promise<void> {
    const session = this.read(req);
    this.endLocal(req, res);
    if (!session) return res.redirect('/');
    try {
      const config = await this.config();
      res.redirect(client.buildEndSessionUrl(config, {
        id_token_hint: session.idToken,
        post_logout_redirect_uri: `${originOf(req)}/`,
      }).href);
    } catch {
      res.redirect('/');
    }
  }

  private async current(req: Request, res: Response): Promise<User | undefined> {
    const session = this.read(req);
    if (!session) return undefined;
    if (session.expiresAt > Date.now() + 10_000) return userOf(session);
    if (!session.refreshToken) {
      this.endLocal(req, res);
      return undefined;
    }
    try {
      const tokens = await this.refreshed(session.refreshToken);
      const fresh = this.sessionOf(tokens, session);
      this.write(req, res, fresh);
      return userOf(fresh);
    } catch (failure) {
      if (failure instanceof client.ResponseBodyError) {
        // the identity provider ended the session (signed out, expired): anonymous now
        this.endLocal(req, res);
        return undefined;
      }
      // the identity provider cannot answer: the session goes on until it can
      log.warn(`tokens not refreshed: ${String(failure)}`);
      return userOf(session);
    }
  }

  /**
   * New tokens for the refresh token, asked for once: it is good for one use, and a page asks for several things at a
   * time, each with the same cookie. Kept a minute for the requests already on their way.
   */
  private refreshed(refreshToken: string): Promise<client.TokenEndpointResponse> {
    const asked = this.refreshing.get(refreshToken);
    if (asked) return asked;
    const answer = this.config().then((config) => client.refreshTokenGrant(config, refreshToken));
    this.refreshing.set(refreshToken, answer);
    answer.then(
      () => setTimeout(() => this.refreshing.delete(refreshToken), 60_000).unref(),
      () => this.refreshing.delete(refreshToken),
    );
    return answer;
  }

  private sessionOf(tokens: client.TokenEndpointResponse, previous?: Session): Session {
    const idToken = tokens.id_token ?? previous?.idToken;
    if (!idToken) throw new Error('no ID token');
    return {
      idToken,
      refreshToken: tokens.refresh_token ?? previous?.refreshToken,
      expiresAt: Date.now() + (tokens.expires_in ?? 300) * 1000,
      roles: rolesOf(tokens.access_token ?? tokens.id_token),
      ...(previous?.secondFactor || gaveSecondFactor(payload(idToken)) ? { secondFactor: true } : {}),
      ...(previous?.askedAgain ? { askedAgain: true } : {}),
    };
  }

  private read(req: Request): Session | undefined {
    return this.codec.open<Session>(readChunked(req, SESSION));
  }

  private write(req: Request, res: Response, session: Session): void {
    writeChunked(req, res, SESSION, this.codec.seal(session), { secure: this.options.secureCookies });
  }

  /** A session cookie for tests: the user is signed in with these claims and roles, for an hour. */
  sessionCookie(claims: Record<string, unknown>, roles: string[] = []): string {
    const idToken = [{ alg: 'none' }, claims, 'test'].map((part) =>
      typeof part === 'string' ? part : Buffer.from(JSON.stringify(part)).toString('base64url')).join('.');
    const sealed = this.codec.seal({ idToken, expiresAt: Date.now() + 3600_000, roles } satisfies Session);
    if (sealed.length > 3500) throw new Error('test session too long for one cookie');
    return `${SESSION}=${sealed}`;
  }
}

function userOf(session: Session): User {
  const claims = payload(session.idToken);
  // the token too: a session of before this was kept
  return { sub: String(claims.sub ?? ''), claims, roles: session.roles, secondFactor: session.secondFactor ?? gaveSecondFactor(claims) };
}

/** As the identity provider says how they proved who they are (RFC 8176): {@code mfa}, more than one factor. */
function gaveSecondFactor(claims: Record<string, unknown>): boolean {
  return Array.isArray(claims.amr) && claims.amr.includes('mfa');
}

/** A JWT's claims, read (the token came from the identity provider's token endpoint, over TLS in production). */
function payload(token: string | undefined): Record<string, unknown> {
  if (!token) return {};
  try {
    return JSON.parse(Buffer.from(token.split('.')[1] ?? '', 'base64url').toString('utf8'));
  } catch {
    return {};
  }
}

/** The platform's roles (those of no business), from the token's project roles. */
function rolesOf(token: string | undefined): string[] {
  return platformRoles(payload(token)[MEMBERSHIPS_CLAIM]);
}

/** Only a path of this portal: never another site. */
function local(path: string): string {
  return path.startsWith('/') && !path.startsWith('//') && !path.startsWith('/\\') ? path : '/';
}

function failed(res: Response, reason: string): void {
  log.warn(`sign-in failed: ${reason}`);
  res.status(401).type('html').send('<!doctype html><meta charset="utf-8"><title>Sign-in</title>'
    + '<p>Signing in did not work. <a href="/login">Please try again</a>.</p>');
}

const WITHOUT: Record<string, { title: string; why: string; out: string; see: string }> = {
  en: { title: 'A second factor is needed', why: 'You signed in with your password alone. This portal also needs a code from your phone, or a touch on your device.', out: 'Sign out, and sign in again', see: 'Your second factor' },
  fr: { title: 'Un second facteur est nécessaire', why: 'Vous vous êtes connecté avec votre mot de passe seul. Ce portail demande aussi un code de votre téléphone, ou un geste sur votre appareil.', out: 'Se déconnecter, puis se reconnecter', see: 'Votre second facteur' },
  de: { title: 'Ein zweiter Faktor ist nötig', why: 'Sie haben sich nur mit Ihrem Passwort angemeldet. Dieses Portal verlangt auch einen Code von Ihrem Telefon oder eine Berührung Ihres Geräts.', out: 'Abmelden und neu anmelden', see: 'Ihr zweiter Faktor' },
  es: { title: 'Se necesita un segundo factor', why: 'Has iniciado sesión solo con tu contraseña. Este portal pide también un código de tu teléfono o un toque en tu dispositivo.', out: 'Cerrar sesión y volver a iniciarla', see: 'Tu segundo factor' },
  pt: { title: 'É necessário um segundo fator', why: 'Iniciou sessão apenas com a palavra-passe. Este portal pede também um código do seu telemóvel ou um toque no seu dispositivo.', out: 'Terminar sessão e voltar a iniciar', see: 'O seu segundo fator' },
};

function withoutSecondFactor(req: Request, res: Response): void {
  log.warn('a session without a second factor was not let in');
  const language = req.acceptsLanguages(Object.keys(WITHOUT)) || 'en';
  const say = WITHOUT[language];
  res.status(403).type('html').send(`<!doctype html><html lang="${language}"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>${say.title}</title>`
    + `<h1>${say.title}</h1><p>${say.why}</p><p><a href="/logout">${say.out}</a></p><p><a href="/second-factor">${say.see}</a></p></html>`);
}

/** A claim's text, trimmed; undefined when absent or empty. */
export function claim(user: User | undefined, name: string): string | undefined {
  const value = user?.claims[name];
  if (value === undefined || value === null) return undefined;
  const text = String(value).trim();
  return text ? text : undefined;
}

/** The full name, else the user name, else the subject. */
export function displayName(user: User): string {
  return claim(user, 'name') ?? claim(user, 'preferred_username') ?? user.sub;
}
