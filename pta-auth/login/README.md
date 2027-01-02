# pta-login

The sign-in pages of Operhythm: Zitadel's login app (Login V2, Next.js) with the agency's pages. Each business's pages show its banner, logo, colours (its `theme.css`) and languages; staff portals and the
console have their own titles, and only the customer site offers to create an account.

## What changes

`overlay/` holds only our files: the image (`Dockerfile`) fetches Zitadel's sources at `ZITADEL_VERSION` (the Zitadel
server's version) and copies `overlay/` over `apps/login` before building. A file with the same path as Zitadel's
replaces it. `patches/` changes a line or two inside a file of Zitadel's, where replacing it would mean copying hundreds:
the build stops when Zitadel changed that place.

| File | What it does |
|---|---|
| `src/lib/pta/brand.ts` | Which business signs in: the auth request's redirect URI (a portal's `/login`) gives the host, and pta-tenant (`/tenants/by-host/{host}?portal=…`) gives the business. The result is cached for a minute. The platform's own pages are used for the console and when no business is found. |
| `src/proxy.ts` | Zitadel's proxy, plus the page's `requestId` passed to the layout in `x-pta-request-id`, and an invitation's portal kept (below) |
| `src/app/(login)/layout.tsx` | The frame: header (banner, logo or initials, name, portal), panel, footer (© and the business's languages) |
| `src/app/brand/[slug]/[file]/route.ts` | A business's `logo`, `banner` and `theme.css`, from pta-tenant, served from the pages' own origin (their CSP allows nothing else) |
| `src/app/(login)/loginname/page.tsx`, `src/components/pta-signin-form.tsx` | E-mail and password on one page (Zitadel asks for the login name first). It uses Zitadel's own `sendPassword` and `resetPassword` actions, so no new server action is published. |
| `src/app/(login)/signedin/page.tsx`, `src/lib/pta/invitation.ts` | Someone invited to work for a business opens its back office, or its coach workspace, from the page that says they are signed in. The invitation's link names the business and the portal, `src/proxy.ts` keeps them in a cookie for an hour, and pta-tenant gives the address: a link leads to no other site. |
| `src/app/(login)/second-factor/page.tsx`, `src/lib/actions/pta-second-factor.ts`, `src/lib/pta/from.ts` | One's own second factor: what one has, one more, one less. The portals open it with `?business=<slug>&portal=WWW` (or `BACKOFFICE`, `WORKSPACE`; `?portal=CONSOLE`), kept half an hour in a cookie for its look and the way back. Setting one up, and giving it, are Zitadel's own pages. |
| `src/lib/pta/second-factor.ts`, `patches/login-settings.patch` | Which portals ask for a second factor ([0022](../../docs/architecture/0022-a-second-factor.md)) |
| `patches/server-actions.patch` | Our one server action (removing one's own second factor) among those Zitadel's build allows. It takes whose it is from the browser's signed session, never from the form. |
| `src/components/totp-register.tsx` | Adding an authenticator app, for who is on the phone itself too; says when the code is wrong |
| `src/components/dynamic-theme.tsx`, `theme-wrapper.tsx` | The page in our panel, without Zitadel's branding |
| `src/styles/pta.css` | The tokens and frame of the portals, with Zitadel's colour variables mapped onto them; a business's `theme.css` sets its own |
| `src/i18n/request.ts` | Our wording (`pta-locales/<lang>.json`) over Zitadel's, including its hosted texts |

The other pages (sign-up, e-mail code, new password, the start of an invitation) are Zitadel's own, in our frame and colours.

Light or dark follows the system's preference. Zitadel drops unknown parameters, so the portals' `pta_mode` can't
reach these pages.

## Settings (environment)

| Variable | |
|---|---|
| `PTA_TENANT_URL` | pta-tenant (default `http://localhost:8086`) |
| `PTA_CALLER_KEY` | its key for pta-tenant (Secret `pta-login`); without it, a pta-tenant that asks gives no brand |
| `PTA_PORTAL_PORTS` | In development, one host serves several portals, one per port: `8081=WWW,8085=BACKOFFICE,8087=WORKSPACE,8088=CONSOLE` |
| `PTA_CONSOLE_ORIGINS` | The console's origins, comma-separated: platform pages |
| `PTA_MFA_PORTALS` | The portals which ask for a second factor, comma-separated, among `BACKOFFICE,WORKSPACE,CONSOLE` (and `WWW`); empty: nobody must have one |
| `PTA_PLATFORM_NAME` | The platform's name (default `Operhythm`) |
| `EMAIL_VERIFICATION` | `true`: an address is checked (a code by e-mail) before the first sign-in |

The rest are Zitadel's own (`ZITADEL_API_URL`, `ZITADEL_SERVICE_USER_TOKEN_FILE`, …), set by its chart.

## Building and trying

```sh
docker build -t pta-login:dev pta-auth/login      # about 2½ minutes
```

`scripts/dev-all.sh` starts it (Compose service `zitadel-login`) and builds it the first time. After a change here,
run `docker rmi pta-login:dev` so it is built again. pta-tenant in dev mode accepts the Host `host.docker.internal`
for these pages (`quarkus.http.host-validation`).

CI (`.github/workflows/ci-auth.yml`, job `zitadel`) builds the image on every run. It publishes it as
`ghcr.io/<owner>/pt-agency/pta-login`, as `sha-<commit>` from main, and as `<x.y.z>` from the tag `v<x.y.z>-pta-login`,
where x.y.z is the Zitadel version.

**After a change here is merged**, name its image in the chart (`zitadel.login.image.tag` of
`pta-auth/zitadel/chart/values.yaml`: `sha-<commit>`, the merge's), then upgrade Zitadel's release
([playbook](../../deploy/PLAYBOOK.md), section 12): it is not deployed by itself. Do not move a version tag already
published: the cluster may keep the image it has under that name.

When Zitadel is upgraded, change `ZITADEL_VERSION`, the chart's tags and the Compose images together. Then compare
the replaced files with Zitadel's new ones (`git diff v<old> v<new> -- apps/login/src/...`), and play the journey "Carol
protects her account".
