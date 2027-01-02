# pta-portal-kit

What every portal's server does, in one place. The portals are Node servers in TypeScript (Express), each serving its
Angular SPA as a backend for frontend: [pta-customers-portal](../pta-customers-portal/README.md),
[pta-backoffice-portal](../pta-backoffice-portal/README.md), [pta-coaches-portal](../pta-coaches-portal/README.md) and
[pta-admin-portal](../pta-admin-portal/README.md). See [ADR 0008](../docs/architecture/0008-node-portals.md).

The kit is a workspace package of the repository (`@pta/portal-kit`, the root `package.json`), imported as TypeScript
source: each portal's build bundles it.

## What it gives

- **Sign-in** (`SignIn`, openid-client): the OpenID Connect code flow with PKCE as a confidential client, at `/login`
  (back to a local path only) and `/logout` (the identity provider's session ended too). The session is an HttpOnly,
  SameSite=Lax cookie, sealed (AES-GCM) with `PTA_SESSION_SECRET` (else the client secret): no token reaches the
  browser; it is refreshed with the refresh token when the access token expires (once for the requests which come
  together: a refresh token is good for one use). The identity provider is Zitadel: the
  portal asks for the profile, a refresh token (`offline_access`) and the account's metadata; the project roles come
  with the tokens. The sign-in pages are those of the business whose host the portal comes back to (`redirect_uri`);
  `ui_locales` is passed on (Zitadel drops other parameters, e.g. the site's `pta_mode`).
- **A second factor** (`PTA_REQUIRE_MFA`, [0022](../docs/architecture/0022-a-second-factor.md)): a portal of who works opens nothing
  to a session whose ID token does not say `mfa`. A page signs in once more, then explains; an API call answers 401. What
  the sign-in said is kept when the tokens are refreshed. Not at a demonstration business. `/second-factor` leads to the
  page where one sees to one's own.
- **Zitadel's API** (`ZitadelApi`): calls as a machine user of the platform's organization (client credentials, the
  token kept until it expires); `metadataValue` and `metadataText` write and read the base64 of metadata. `ZitadelPeople`: accounts, their
  roles in the project, their invitations, and removing the second factor of who lost their phone, for the console and the
  back office.
- **The business of the request** (`TenantResolver`, `businessOfRequest`): the one of `PTA_TENANT`, else the one
  pta-tenant registers for the host and the portal (cached a minute per host); an unknown host answers 404, a suspended
  business 503 (`BusinessSuspended`). `businessPortal()` puts it together with the sign-in.
- **Roles** (`businessRoles`, `rolesHere`, `requireRole`): owner, staff, coach of the business served, from the project
  roles `<slug>:<role>` of the claim `urn:zitadel:iam:org:project:roles` (owner implies staff); a role in another
  business counts for nothing. A role without a colon is the platform's (`operator`): the user's `roles`.
- **Relays** (`Service`): calls to the services with the business (`X-PTA-Tenant`), who calls and its key (`callsAs`, `PTA_CALLER_KEY`; never to Zitadel),
  timeouts, JSON or bytes; their
  refusals become problem documents for the SPA (`relay`, `relayDetail`, `problems`), an unreachable service a 502.
- **Requests**: path and query readers (`uuid`, `optionalDate`, `text`, `list`, `flag`: a malformed one is a 404, as
  JAX-RS did) and body readers (`bodyDate`, `bodyTime`, `bodyUuid`, `bodyNumber`, `bodyText`, `bodyTexts`: a 400);
  `requireRequestHeader`: state-changing calls need `X-PTA-Request: 1`, which the SPA sends (CSRF protection with the
  Lax cookie). JSON answers leave nulls out.
- **Gifts** (`Gifts`): the passes and subscriptions offered by e-mail (pta-customer) with their payments (pta-invoicing), the
  same for every portal: whoever offers is the person signed in, and only the owner's are free.
- **Files** (`sendFile`): what a digital product holds, whole or by parts for the players.
- **The SPA** (`spa`): the Angular build with its client-side routes (the content-named files cached for good), or, in
  development, the Angular dev server behind the portal (`PTA_DEV_SERVER`, websockets included, for live reload).
- **What a page may do** (`pagePolicy`): the headers of every answer. A page runs its own scripts only, shows its own
  pictures and the map server's (`PTA_MAP_TILES_URL`), and is never shown inside another site; any other answer runs
  nothing. A page that needs something from another address needs it added there: its scenarios fail otherwise.
- **Brand files** (`brandFiles`): `/brand/logo`, `/brand/banner`, `/brand/theme.css`… of the business, from pta-tenant.
- **Maps** (`mapSettings`): the map server (`PTA_MAP_TILES_URL`, swisstopo's by default), its attribution and the countries it covers, for the SPA.
- **Running** (`serve`, `portalConfig`): the settings from the environment (development defaults; required ones in
  production), the site on `PORT` and health checks on `PTA_MANAGEMENT_PORT` (`/q/health`, `/live`, `/ready`), stopped
  cleanly on SIGTERM.
- **Tests** (`@pta/portal-kit/testing`): `Stub`, a fake of the services (as WireMock), and `signIn.sessionCookie()`, a
  session for given claims.

## Commands

The portals' `package.json` run them: `pta-portal-dev <ng port>` (the server with `tsx watch` in front of `ng serve`)
and `pta-portal-build` (esbuild: `dist/server.mjs`, one file, which is then started once on its own, as in the image: the build
fails if it does not start). In the kit: `npm test -w pta-portal-kit`.
