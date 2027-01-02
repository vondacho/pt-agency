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

A journey also fails when a page tried what its own policy refuses.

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

Who works signs in with a second factor: their authenticator apps are `src/authenticator.ts`, whose keys stay in
`target/authenticators.json` for as long as the platform runs.

New people get a new address each time, and a studio that opens a new slug. What the others did stays, as on any
platform: after some runs, Alice has no invitation left this year, and "A class is cancelled, paid with a card"
cannot be played again, its class is gone, nor "Emma trains at home, online and at the gym", her times are taken,
nor "Clara closes her account", her class has a single seat; start the platform again.

## The presentation

When all the journeys played passed, `target/operhythm-journeys.html` tells them: a slide per sentence, with what whoever
acted had on their screen. One file, to open with a double-click, offline too, and to give to anybody: the people are made
up. Arrows, or a swipe; `o` shows all the slides; printed, it makes a PDF with a slide a page. The nightly run keeps its
own for 90 days (Actions, `journeys`, the artifact `operhythm-journeys`).

The same as a site, `target/operhythm-journeys-site` (the artifact `operhythm-journeys-site`): `index.html`, its style and
script, and the pictures as files, in a folder for each story. Copy the whole folder anywhere on a web server, by FTP for
instance; to put a newer one in its place, empty it first. A visitor's browser fetches a picture only when it is about to
be shown.

A new scenario is in it with nothing else to write: a picture is taken at the end of each step. A step may choose what to
show instead, in one or several pictures: `Show.now('Paying')`, `Show.the(element)`, which draws a line around it, and
`reads(...)` for an e-mail (`features/steps/show.ts`). `unseen(...)` leaves out what another journey shows already.

Its own scenarios are played without the platform, on each pull request too:

```sh
npm run test:acceptance -w pta-journeys
```

## When one fails

- `target/screenshots`: what the person saw.
- `target/cucumber/pta-journeys.html`: the report.
- `target/platform.log`: the start; then each service's `target/dev.log`, each portal's `dev.log`, and
  `pta-auth/target/*.log`.

On GitHub, all of them are kept with the failed run.

## What is where

- `features`: the journeys; `features/steps`: their steps.
- `src/platform.ts`: starts and stops the platform; `src/people.ts`: who takes part, each with a browser;
  `src/mailbox.ts`: their e-mails; `src/authenticator.ts`: the codes of their phone's app; `src/stripe-played.ts`: Stripe;
  `src/album.ts`: the pictures.
- `presentation`: what makes the HTML file, its page, and its scenarios.
