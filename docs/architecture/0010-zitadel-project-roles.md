# 0010 Zitadel instead of Keycloak: a business's roles are project roles

**Status:** Accepted, 2026-12-16 (supersedes [0004](0004-one-sign-in-organizations.md))

## Context

Keycloak was the heaviest pod of the cluster: 728 MB, 484 MB once tuned. Zitadel (Go) and its Login V2 (Next.js)
together need about 230 MB. What 0004 asked for still holds: one login for a coach of several businesses, staff of
one business nobody at another, a customer a participant of each business on its own. Only the portals talk to the
identity provider: the Quarkus services never see a token.

## Decision

One Zitadel instance, one organization (`platform`) and one project (`pta`) for the whole platform; accounts start
afresh (none migrated from Keycloak).

- A business's roles are **project roles** named `<slug>:owner`, `<slug>:staff`, `<slug>:coach`; the platform's
  operator has `operator`. Whoever has one of them signs in to their portal with a second factor
  ([0022](0022-a-second-factor.md)). A person's roles are their grant in the project. The project puts the roles in the tokens
  (claim `urn:zitadel:iam:org:project:roles`); pta-portal-kit's `Memberships` reads `<slug>:<role>`, and only the
  request's business counts, as before.
- A customer account's participant in a business is its **metadata** `customers.<slug>` = the customer's id, in the
  ID token through the scope `urn:zitadel:iam:user:metadata`; the customer site sets it (machine user
  `pta-registration`) and finds who holds one by searching the metadata.
- Each portal is an OIDC app of the project; Zitadel has no wildcard redirect URIs and drops unknown scopes, so a
  business's sign-in pages are chosen by the **host the portal comes back to** (its `redirect_uri`), and pta-console
  adds a business's hosts to its portals' apps.
- `pta-auth/zitadel/setup` (an idempotent script on Zitadel's API) makes the project, apps, machine users, policies
  and SMTP; in development also the dev accounts.

## Consequences

- pta-console creates a business's roles and adds its hosts to the apps, and invites its people (an account, an
  invitation to Login V2, a grant) through Zitadel's API as `pta-console-sa`.
- An **owner manages their own team** in the back office: it gives and takes `<slug>:coach` and `<slug>:staff` as the
  machine user `pta-team`, an `ORG_USER_MANAGER` like `pta-registration`. Zitadel has no narrower right than every
  account's roles, so that only this business's two roles are written is the back office's own rule (`src/team.ts`,
  proven by its tests). Owners stay the operator's to name. The name an owner gives someone is the account's metadata
  `team.<slug>`: the account's own name, and the other businesses, are never shown.
- An account whose address was never confirmed, but which has a password, gets no role: whoever made it may not be the
  person meant.
- Roles come with the tokens: an access token lasts **15 minutes** (Zitadel's default is 12 hours), then the portals ask
  again.
- The sign-in pages are our fork of Login V2 (`pta-login`, `pta-auth/login`): our files laid over Zitadel's sources
  of the same version. They read the business's brand from pta-tenant by the redirect URI's host. Zitadel drops
  unknown parameters, so the pages follow the system's light or dark mode, not the site's `pta_mode`. E-mail and
  password are asked on one page, and an address is checked by a code before the first sign-in. Passkeys are not
  offered; a second factor is ([0022](0022-a-second-factor.md)).
- Each Zitadel upgrade means rebuilding `pta-login` from the new sources and checking our replaced files against
  Zitadel's new ones.
- Client ids are Zitadel's (numbers): each portal needs `PTA_OIDC_CLIENT_ID` besides its secret; in development
  `scripts/dev-all.sh` takes them from what the setup wrote.
- The `customer_id` of the legacy business and the Keycloak realm, theme and chart went away at the cutover (18 December
  2026).
