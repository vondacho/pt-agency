import type { NextFunction, Request, RequestHandler, Response } from 'express';
import { log } from './log.ts';
import { businessRoles, MEMBERSHIPS_CLAIM } from './memberships.ts';
import { problem } from './problems.ts';
import type { SignIn } from './signin.ts';
import { asset, type Business, type TenantResolver } from './tenant.ts';

/**
 * The signed-in person's roles in the request's business (the host's, or the fixed one): {@code staff} at one business
 * is nobody at another. Their business roles come from the memberships claim; those granted otherwise are dropped.
 */
export async function rolesHere(signIn: SignIn, req: Request, res: Response): Promise<Set<string>> {
  const user = await signIn.user(req, res);
  if (!user) return new Set();
  return businessRoles(user.roles, user.claims[MEMBERSHIPS_CLAIM], req.pta?.tenant);
}

/** Only for who has the role in the request's business: 403 otherwise. */
export function requireRole(signIn: SignIn, role: string): RequestHandler {
  return (req: Request, res: Response, next: NextFunction) => {
    rolesHere(signIn, req, res)
      .then((roles) => next(roles.has(role) ? undefined : problem(403, `For the business's ${role} only.`)))
      .catch(next);
  };
}

const BRAND_FILES: Record<string, string[]> = {
  logo: ['logo.svg', 'logo.png'],
  banner: ['banner-1', 'banner'].flatMap((n) => ['jpg', 'webp', 'png', 'svg'].map((ext) => `${n}.${ext}`)),
  favicon: ['favicon.svg', 'favicon.png', 'favicon.ico'],
  'theme.css': ['theme.css'],
};

export const BRAND_TYPES: Record<string, string> = {
  svg: 'image/svg+xml',
  png: 'image/png',
  jpg: 'image/jpeg',
  webp: 'image/webp',
  ico: 'image/x-icon',
  css: 'text/css; charset=utf-8',
  json: 'application/json',
};

/**
 * The business's brand files a staff portal's header is drawn with, as on its sign-in pages: {@code /brand/logo} (SVG
 * first, else PNG), {@code /brand/favicon} (its browser tab's icon), {@code /brand/banner} (its first header picture) and {@code /brand/theme.css} (its colours). Its own
 * files in pta-tenant; 404 when it has none (initials, the platform's navy).
 */
export function brandFiles(resolver: TenantResolver): RequestHandler {
  return async (req: Request, res: Response) => {
    const candidates = BRAND_FILES[req.params.file as string];
    if (!candidates) {
      res.status(404).end();
      return;
    }
    let business: Business | undefined;
    try {
      business = await resolver.ofRequest(req);
      const name = business && candidates.find((n) => asset(business!, n));
      if (!business || !name) {
        res.status(404).end();
        return;
      }
      const file = await resolver.registry.asset(business.tenant.id, name);
      res.set({
        'Content-Type': BRAND_TYPES[name.substring(name.lastIndexOf('.') + 1)],
        'Cache-Control': 'private, max-age=300',
        'X-Content-Type-Options': 'nosniff',
      }).send(file.data);
    } catch (failure) {
      log.warn(`brand file ${req.params.file} not served: ${String(failure)}`);
      if (!res.headersSent) res.status(502).end();
    }
  };
}
