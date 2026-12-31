# pta-documentation

Makes the functional documentation, [`docs/functional`](../docs/functional): every scenario of the platform as pages to
read in a browser, laid out as Serenity BDD's reports: capabilities, their features, their rules and scenarios
([0015](../docs/architecture/0015-acceptance-tests.md)).

GitHub shows the source of an HTML file, not the page: open `docs/functional/index.html` from your copy of the repository,
or copy the folder anywhere on a web server. It needs nothing else, nor the Internet.

## After changing a scenario

From the root, once `npm ci` is done:

```sh
npm run make -w pta-documentation    # then commit docs/functional
npm run check -w pta-documentation   # only says whether it is up to date
```

A pull request that changes a scenario without it fails, and names the pages that are behind.

## Capabilities

A capability brings together what several modules tell of it: booking is on the site, in the bookings' service and in the
payments'. [`src/capabilities.ts`](src/capabilities.ts) names them, in the order of the first page, each with its features:
a file, or a folder for all those in it. A feature under no capability, or under two, stops the making, which names it.

## What is where

- `src/read.ts`: reads the `.feature` files; `src/pages.ts`: the pages; `src/site.ts`: the folder.
- `src/style.css`, `src/script.js`: copied as they are.
- `features`: its own scenarios (`npm run test:acceptance -w pta-documentation`).
