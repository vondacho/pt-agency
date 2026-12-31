# 0015 Behaviour specified by scenarios, run as acceptance tests

**Status:** Accepted, 2026-12-28.

## Context

What the platform does was told in the READMEs and, in detail, by the tests' code only. The tests replaced the other
services by answers written by hand, which nothing compared with what those services really say.

## Decision

- **Scenarios first**: a change of behaviour starts with its scenarios in Gherkin, in English, agreed before the code. They
  run, fail, then pass. A step not written yet fails the build.
- **In the business's words**: no address, JSON, identifier or button name. Rules are `Rule:`; the same people come back
  (Alice has a pass, Bob none, Nora is new).
- **On the services, Cucumber through the HTTP API**, with a real PostgreSQL: `src/test/resources/features/<capability>`,
  run by `AcceptanceTest`. What a service tells the others is checked where it leaves it, its events.
- **[Microcks](https://microcks.io) plays the other services**, from their own files: the contract each writes when built
  (`doc/openapi.yaml`), its examples (`doc/examples.yaml`) and how long it takes (`doc/metadata.yaml`). A scenario may slow
  one down, to see a time-out.
- **Each service proves its own examples**, seeds as data: its `ContractTest` has Microcks call it and check its answers
  against the contract, then compares each example with the real answer. An example that is no longer true fails there.
  A contract has one title in every profile: it is the name the examples are found by.
- **On the portals, Cucumber with Serenity/JS (Screenplay) and Playwright** (`pta-<portal>/features`): the portal's own
  server and pages, someone signed in already, the services played by the same Microcks files, on a computer's and a
  phone's screen. What portals share is in `pta-acceptance`. Paying is done on a page of ours, played at the address the
  examples give.
- **What a person does shows afterwards**: Microcks remembers a cancellation, a purchase or a payment, as told in the
  service's `metadata.yaml`.
- **Stripe is played too**, from the part of its public contract we call (`pta-invoicing/src/test/resources/stripe`),
  written by hand: no build checks it against Stripe, unlike our own services'. `StripeItselfTest` (pta-invoicing) does,
  each night, in Stripe's test mode: a checkout opened and read back, a payment refunded once.
- **A few full journeys** (`pta-journeys`) check that the parts work together: sign-in, e-mails, events, one portal
  showing what was done in another. They go through the portals, on the whole platform as `scripts/dev-all.sh` starts it;
  nothing is played but Stripe. Each night and on demand (`journeys.yml`), not on pull requests: they are slow, and a
  module's own scenarios already say what it does.
- **The journeys are also a presentation**: `operhythm-journeys.html`, a slide per sentence with the real screen, made by
  each run in which all passed ([pta-journeys](../../pta-journeys/README.md#the-presentation)). Serenity/JS's own photos
  follow each click, not the sentences: they are kept for failures.
- **The scenarios are the functional documentation** (added 2026-12-31): `docs/functional`, pages made from all the
  `.feature` files, by capability rather than by module ([pta-documentation](../../pta-documentation/README.md)). It is
  committed, and a pull request whose scenarios changed without it fails. It says what the scenarios are, not whether they
  passed: that is in each module's report.
- **Stripe's own page is in no test**: Stripe protects it against being driven by one. The journeys pay on ours.
- **Existing tests stay**: they hold the technical details; scenarios are for what users can tell.
- **Technical tests read the same examples**: in pta-booking and pta-customer, Microcks answers all the tests. What no
  seeded data holds is made up in the tests' own `src/test/resources/microcks`, never in a service's examples. A service
  out of order (503) is told by the tests too: no contract promises it.
- **pta-invoicing's technical tests keep WireMock**: they check what was sent to the other services and to Stripe (the
  amount, the key, how many times), and Microcks does not keep what the calls it received contained.
- **What is deployed is tested too** (added 2026-12-31): the cluster runs native executables, and a class or a file one
  lacks shows nowhere else: for a time no phone number could be saved in production, all tests being green. Each service
  tells a short story of its own (`<Service>IT`, `@QuarkusIntegrationTest`) from outside only: its API, the messages on
  NATS, the e-mails received. It runs on the JVM and on the native executable, on the pull request and before the image is
  published. It is not in Gherkin: it tells nothing new, and checks that every kind of document is written and read. The
  scenarios and `ContractTest` stay on the JVM: they set up and look at what is inside the service.
- **One module after the other**: pta-booking, the back office, pta-customer, pta-invoicing, pta-shopping, pta-tenant,
  pta-training, the customers' portal, then the other portals.

## Consequences

- `target/cucumber/<module>.html` is documentation that is true: it says what was just checked. A pull request keeps it
  among its artifacts.
- Tests need Docker for one more image, `microcks/microcks-uber`, and some 20 seconds more per module.
- A pull request that changes a service takes some minutes more, for its native executable.
- What breaks between two modules is seen the next morning, not on the pull request.
- A change to a service's `doc` runs the tests of those who call it too.
