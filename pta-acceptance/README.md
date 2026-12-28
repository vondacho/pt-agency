# pta-acceptance

What the portals' scenarios share ([0015](../docs/architecture/0015-acceptance-tests.md)):

- `ServicesPlayed`: Microcks, playing the platform's services from their `pta-<service>/doc`.
- `Portal`: a portal's own server and pages, with a browser for each person of the scenarios, signed in already.
- `pta-acceptance`: runs a portal's `features/`, on a computer's and a phone's screen at once; reports in
  `target/cucumber`.

A portal keeps its features, steps and tasks (Screenplay) in its own `features/`.
