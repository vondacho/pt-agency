import { createHash, generateKeyPairSync, randomUUID } from 'node:crypto';
import type { Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import express from 'express';
import { exportJWK, SignJWT } from 'jose';

const ROLES_CLAIM = 'urn:zitadel:iam:org:project:roles';

/**
 * A fake OpenID provider for tests, shaped as Zitadel: the issuer at the root, discovery, keys, the token endpoint (code
 * with PKCE, refresh), end session; the project roles in the tokens.
 */
export class FakeIdp {
  readonly codes = new Map<string, { challenge: string; nonce: string; claims: Record<string, unknown> }>();
  readonly refreshTokens = new Set<string>();
  tokenRequests: URLSearchParams[] = [];
  expiresIn = 300;
  /** the project roles granted, e.g. operator, lucia-nunez:staff */
  roles: string[] = [];
  claims: Record<string, unknown> = { sub: 'u-1', name: 'Alice Martin' };

  private constructor(
    private readonly server: Server,
    readonly issuer: string,
    private readonly key: import('node:crypto').KeyObject,
  ) {}

  static async start(): Promise<FakeIdp> {
    const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    const jwk = { ...(await exportJWK(publicKey)), kid: 'k1', alg: 'RS256', use: 'sig' };
    const app = express();
    app.use(express.urlencoded({ extended: false }));
    let idp: FakeIdp | undefined;
    app.get('/.well-known/openid-configuration', (_req, res) => {
      const base = idp!.issuer;
      res.json({
        issuer: base,
        authorization_endpoint: `${base}/oauth/v2/authorize`,
        token_endpoint: `${base}/oauth/v2/token`,
        jwks_uri: `${base}/oauth/v2/keys`,
        end_session_endpoint: `${base}/oidc/v1/end_session`,
        response_types_supported: ['code'],
        subject_types_supported: ['public'],
        id_token_signing_alg_values_supported: ['RS256'],
        code_challenge_methods_supported: ['S256'],
      });
    });
    app.get('/oauth/v2/keys', (_req, res) => res.json({ keys: [jwk] }));
    app.post('/oauth/v2/token', async (req, res) => {
      const form = new URLSearchParams(req.body as Record<string, string>);
      idp!.tokenRequests.push(form);
      const answer = await idp!.token(form);
      res.status(answer.error ? 400 : 200).json(answer);
    });
    const server = await new Promise<Server>((resolve) => {
      const s = app.listen(0, '127.0.0.1', () => resolve(s));
    });
    idp = new FakeIdp(server, `http://127.0.0.1:${(server.address() as AddressInfo).port}`, privateKey);
    return idp;
  }

  /** The user signs in at the provider: the code it sends back to the portal. */
  authorize(authorizationUrl: string, claims = this.claims): { code: string; state: string } {
    const url = new URL(authorizationUrl);
    const code = randomUUID();
    this.codes.set(code, {
      challenge: url.searchParams.get('code_challenge')!,
      nonce: url.searchParams.get('nonce')!,
      claims,
    });
    return { code, state: url.searchParams.get('state')! };
  }

  close(): Promise<void> {
    this.server.closeAllConnections();
    return new Promise((resolve) => this.server.close(() => resolve()));
  }

  private async token(form: URLSearchParams): Promise<Record<string, unknown>> {
    if (form.get('grant_type') === 'authorization_code') {
      const granted = this.codes.get(form.get('code') ?? '');
      const verifier = form.get('code_verifier') ?? '';
      const challenge = createHash('sha256').update(verifier).digest('base64url');
      if (!granted || granted.challenge !== challenge) return { error: 'invalid_grant' };
      this.codes.delete(form.get('code')!);
      return this.tokens(granted.claims, granted.nonce);
    }
    if (form.get('grant_type') === 'refresh_token') {
      const token = form.get('refresh_token') ?? '';
      // good for one use, as Zitadel's
      if (!this.refreshTokens.delete(token)) return { error: 'invalid_grant', error_description: 'Session not active' };
      return this.tokens(this.claims);
    }
    return { error: 'unsupported_grant_type' };
  }

  private async tokens(claims: Record<string, unknown>, nonce?: string): Promise<Record<string, unknown>> {
    const now = Math.floor(Date.now() / 1000);
    const roles = { [ROLES_CLAIM]: Object.fromEntries(this.roles.map((r) => [r, { '1': 'platform.localhost' }])) };
    const idToken = await new SignJWT({ ...roles, ...claims, ...(nonce ? { nonce } : {}) })
      .setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(this.issuer)
      .setAudience('pta-test')
      .setIssuedAt(now)
      .setExpirationTime(now + this.expiresIn)
      .sign(this.key);
    const accessToken = await new SignJWT(roles)
      .setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(this.issuer)
      .setExpirationTime(now + this.expiresIn)
      .sign(this.key);
    const refreshToken = randomUUID();
    this.refreshTokens.add(refreshToken);
    return { access_token: accessToken, id_token: idToken, refresh_token: refreshToken, token_type: 'Bearer', expires_in: this.expiresIn };
  }
}
