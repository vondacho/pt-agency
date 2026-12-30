# Demo businesses

Seven made-up businesses to show the platform. Each has its brand, catalogue, a four-week planning, customers with
their subscriptions and bookings, and accounts for its owner, desk, coaches and two or three customers. Their slugs start with
`demo-`. pta-tenant marks them `demo`: they take **no online payment** (Stripe stays off; the back office's payments
page says so), and only a demo business can be removed.

| Slug | Business | Offer |
|---|---|---|
| `demo-ski-school` | École de ski Haut-Val | group lessons, kids' snow garden, private lessons; fr, en, de |
| `demo-dance-school` | Studio Contretemps | weekly classes, trial class, 10-class card, monthly pass |
| `demo-massage` | Cabinet Ondine | massages by appointment, single massage and packs of five |
| `demo-gym` | Le Socle Fitness | group classes, personal training, memberships and cards |
| `demo-conditioning` | Élan Préparation Physique | small-group conditioning, assessments (at the centre or remote) |
| `demo-nutrition` | Assiette Claire | nutrition consultations by appointment (at the practice or remote) |
| `demo-winter-scooter` | Glisse Boréale | guided snow scooter rides, cards of three and five rides; fr, en |

## Files

- `businesses/<slug>/<slug>.json`: everything about one business. Its name, offer and languages; its look (colours and
  motif); its tagline, subline, contact and site texts; its people (with their roles, bio and appointment hours); its
  venues, articles, weekly timetable, customers (what they hold) and appointments to book.
- `brand.ts`: draws the brand from the look: `logo.svg`, `favicon.svg`, `banner-1.svg`, `banner-2.svg`, `theme.css`, and
  `messages.json` from the texts.
- `businesses/<slug>/banner-1.jpg`, `banner-2.jpg`…: the business's own pictures, under the names the portals look for
  (`logo.svg|png`, `banner[-n].jpg|webp|png|svg`, `favicon.svg|png|ico`). Each takes the place of the drawn file of the
  same name (`banner-1.jpg` of `banner-1.svg`).
- `demo.ts`: the commands below. It reuses the Zitadel helpers of `pta-auth/zitadel/setup/setup.ts`.
- `demo.sh`: runs `demo.ts` against the cluster (see below).
- `.passwords.env` (git-ignored, written by `demo.ts`): each account's e-mail and password. Passwords are made the first
  time and kept. `reset` sets them again, and `remove` deletes the lines.

## Commands

```sh
npx tsx demo/demo.ts add    <slug ...|all> [--dry-run]   # registers it, its brand and accounts; its content if it has none
npx tsx demo/demo.ts reset  <slug ...|all> [--dry-run]   # back to its file: brand, passwords, content (planning from today)
npx tsx demo/demo.ts remove <slug ...|all> [--dry-run]   # content, accounts, roles, redirect URIs, then the business
npx tsx demo/demo.ts list
```

`add` registers the business. If it already exists as a demo, `add` brings its brand back to the file and leaves its
content alone. It refuses a slug that a real business has. `reset` is the way to start a demo over: the planning
starts again from tomorrow, and changes made in the back office are undone.

On the **dev stack** (`PTA_CALLERS=off scripts/dev-all.sh` running: its services then ask nobody for a key), the defaults reach the services. Zitadel needs its setup PAT:

```sh
ZITADEL_URL=http://localhost:8180 ZITADEL_TOKEN_FILE=pta-auth/target/zitadel-bootstrap/setup.pat \
  npx tsx demo/demo.ts add demo-gym
```

The business is then at `http://demo-gym.localhost:8081` (site), `:8085` (back office) and `:8087` (coaches).

On the **cluster**, `demo/demo.sh <command> …`. It opens port-forwards to pta-tenant, pta-booking, pta-shopping and
pta-customer, reads the setup account's PAT from the Secret `pta-setup-sa-pat` into a temporary file, and the back
office's key for the services from `pta-backoffice-portal-zitadel`. Each business is at
`<slug>.operhythm.online` (site), `<slug>.office.operhythm.online` and `<slug>.coach.operhythm.online`, unless its file
names another label (`"hosts": {"coach": "instructor"}`: the ski school's workspace, and `practicer` the massage
practice's). The DNS records
and the portals' extra hosts come first, also for a business added to these files later: see
[deploy/PLAYBOOK.md](../deploy/PLAYBOOK.md), section 13.

Environment of `demo.ts`:
- `PTA_TENANT_URL`, `PTA_BOOKING_URL`, `PTA_SHOPPING_URL`, `PTA_CUSTOMER_URL`.
- `ZITADEL_URL`, and `ZITADEL_TOKEN` or `ZITADEL_TOKEN_FILE`.
- `PTA_CALLER_KEY`: the back office's key, when the services ask who calls.
- `DEMO_DOMAIN`: unset for the dev stack.

No e-mail is sent: the accounts are made with verified `@<slug>.example.com` addresses.
