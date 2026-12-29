# pta-journeys

A few full journeys, through the portals, on the whole platform started for real: that its parts work together
([0015](../docs/architecture/0015-acceptance-tests.md)). What each part does is told by its own scenarios; here, a journey
is worth adding only when it crosses several.

Real: the services, their database and events, the sign-in (Zitadel and its pages), the e-mails (read in GreenMail), the
portals. Played: Stripe, by Microcks from [pta-invoicing's files](../pta-invoicing/src/test/resources/stripe), with a page
of ours to pay on. What Stripe itself answers is checked apart, by
[`StripeItselfTest`](../pta-invoicing/README.md#tests), in the same workflow.

They run each night and on demand (`.github/workflows/journeys.yml`), on a computer's screen; phones are checked portal by
portal.

## Run them here

They need what `scripts/dev-all.sh` needs (Java, Maven, Node 24, Docker with Compose v2), some 10 GB of memory, and its
ports free. From the root, once `npm ci` is done:

```sh
npx playwright-core install chromium-headless-shell   # once; or PTA_CHROMIUM=<a Chromium already there>
npm run journeys -w pta-journeys
```

The platform takes two minutes to start. When writing a journey, start it once, then play it as often as needed:

```sh
npm run platform -w pta-journeys                                    # Ctrl-C stops it
PTA_JOURNEYS_RUNNING=true npm run journeys -w pta-journeys -- --name "Nina's first class"
```

New people get a new address each time, and a studio that opens a new slug. What the others did stays, as on any
platform: after some runs, Alice has no invitation left this year, and once its class is cancelled "Paid with a card"
cannot be played again; start the platform again.

## When one fails

- `target/screenshots`: what the person saw.
- `target/cucumber/pta-journeys.html`: the report.
- `target/platform.log`: the start; then each service's `target/dev.log`, each portal's `dev.log`, and
  `pta-auth/target/*.log`.

On GitHub, all of them are kept with the failed run.

## What is where

- `features`: the journeys; `features/steps`: their steps.
- `src/platform.ts`: starts and stops the platform; `src/people.ts`: who takes part, each with a browser;
  `src/mailbox.ts`: their e-mails; `src/stripe-played.ts`: Stripe.
