# pta-acceptance

What the portals' scenarios share ([0015](../docs/architecture/0015-acceptance-tests.md)):

- `ServicesPlayed`: Microcks, playing the platform's services from their `pta-<service>/doc`; one can be put out of
  order.
- `Portal`: a portal's own server and pages, with a new browser for each person of each scenario, signed in already or a
  visitor, in the language they read. Browsers reach nothing outside the machine.
- `payment-page.ts`: the payment provider's page, as short as can be ("Pay", "Back"), at the address pta-invoicing's
  examples send people to (`payment.test`).
- `other-sites.ts`: a map server (`map.test`), and somebody else's site which shows the portal inside its own page
  (`elsewhere.test`).
- `protected-pages.ts`: the steps of each portal's `features/pages/protected-pages.feature`. With it, any scenario fails
  whose page tried what its own policy refuses.
- `pta-acceptance`: runs a portal's `features/`, on a computer's and a phone's screen at once; reports in
  `target/cucumber`.

A portal keeps its features, steps and tasks (Screenplay) in its own `features/`.
