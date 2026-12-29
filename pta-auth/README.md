# pta-auth
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-auth.yml/badge.svg)

Sign-in of the platform's portals, on [Zitadel](https://zitadel.com): pta-customers-portal (participants),
pta-backoffice-portal (owner and staff), pta-coaches-portal (coaches) and pta-admin-portal (the platform's operators)
sign in with the OpenID Connect code flow and PKCE: passwords never reach the portals. The services never see a token.

| Path | What |
|---|---|
| [`zitadel/`](zitadel/README.md) | Zitadel itself: its Helm chart, the script that sets an instance up, the development proxy; how to deploy it |
| [`login/`](login/README.md) | `pta-login`, the sign-in pages: Zitadel's login app with the agency's pages |

Until December 2026 this was Keycloak: see [ADR 0010](../docs/architecture/0010-zitadel-project-roles.md).

## One sign-in, several businesses

One organization and one project serve the whole platform. A person who works for a business has a role of the project
named after its slug (as pta-tenant registers it): **`<slug>:owner`** (its money and settings; an owner is staff too),
**`<slug>:staff`** (its back office), **`<slug>:coach`** (its coach workspace). Léa can be a coach of two businesses,
Lucia owner and coach of her own. The platform's operators have **`operator`**, which opens the console only.

The portals read the roles in the claim `urn:zitadel:iam:org:project:roles` and grant those of the business they serve
the request for, and only those (pta-portal-kit's `Memberships`).

**pta-admin-portal** creates a business's three roles when it registers it ("bring up to date" for an existing one),
adds its hosts to the portals' apps (Zitadel accepts no wildcard address) and gives people their roles, inviting by
e-mail who has no account yet. pta-booking's instructor of a coach names their account id.

**pta-backoffice-portal** lets an owner add and remove their coaches and staff (its Team page), as the machine user
**`pta-team`**: these two roles of their own business only.

## Sign-up

Only customers create their account themselves, on their business's sign-up page: a code sent by e-mail checks the
address before the first sign-in. Back on pta-customers-portal they complete their profile: it finds the participant
pta-customer already knows by this verified e-mail **in the site's business**, or creates it, and links the account to
it by the metadata `customers.<slug>` (the customer's id), as the machine user **`pta-registration`**. One account is a
participant of each business on its own.

## Languages of the sign-in pages

English, French, German, Spanish and Portuguese; a business's pages offer its own languages (pta-tenant). The language
shown is the one the portal asks for (`ui_locales`, from `/login?ui_locales=…`). Our wording is in
`login/overlay/pta-locales/<lang>.json`, over Zitadel's.

## Development

`scripts/dev-all.sh` starts it all on http://localhost:8180 and sets it up with `zitadel/setup/dev.json`, **test
credentials only**: alice, bob and carol (customers), fabien and lucia (owners), dana (staff of both businesses), lea
(coach of both), marco (coach of Fabien), olga (operator), all `@example.ch`.

The e-mails go to **GreenMail**, which the script starts on the host (SMTP :3025). Read them at http://localhost:8090,
or with its API: `GET http://localhost:8090/api/user/<e-mail>/messages/INBOX/`.
