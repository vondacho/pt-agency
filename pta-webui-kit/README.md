# pta-webui-kit

What the pages of the four portals share, in one place: [pta-customers-portal](../pta-customers-portal/README.md),
[pta-backoffice-portal](../pta-backoffice-portal/README.md), [pta-coaches-portal](../pta-coaches-portal/README.md) and
[pta-admin-portal](../pta-admin-portal/README.md). Their servers share [pta-portal-kit](../pta-portal-kit/README.md). See
[decision 0020](../docs/architecture/0020-shared-webui-kit.md).

It is Angular code in TypeScript, never built nor published by itself: each portal compiles what it uses of it with its
own pages, found by its path (`paths` in the portal's `webui/tsconfig.json`).

| Import | What it gives |
|---|---|
| `@pta/webui-kit/i18n` | The language of the pages: those offered (`configure`), the one in effect (`lang`, `locale`), chosen (`setLang`) or suggested (`suggestLang`); `speaks` makes a portal's `t` and `tp` from its dictionaries |
| `@pta/webui-kit/api` | The header of the calls that change something (`ptaRequestHeader`), and the message of a failed call (`problemDetail`) |
| `@pta/webui-kit/dates` | Days, moments and times as the lists write them, today, days later |
| `@pta/webui-kit/calendar`, `schedule` | Weeks and months of the plannings, and sessions side by side in them |
| `@pta/webui-kit/sort` | Tables sorted by a click on a column's header |
| `@pta/webui-kit/theme` | Light or dark |
| `@pta/webui-kit/map/…` | The map and its pins (Leaflet, fetched when first shown), and the button that shows it |

**What it says** is in the portals' dictionaries, not here (`say`): a portal that uses the map has `map.label`,
`map.failed`, `map.show` and `map.hide`; `dayHeading` needs `calendar.today` and `calendar.tomorrow`; `problemDetail`
needs `errors.expired`, `errors.forbidden`, `errors.generic` and `refusals`.

**What stays in the portals**: the pages, the dictionaries and the look of each.

```bash
npm test -w pta-webui-kit
```

A change here tests, builds and deploys the four portals.
