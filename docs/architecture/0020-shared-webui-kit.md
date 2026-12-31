# 0020 The portals' pages share a kit

**Status:** Accepted, 2026-12-31.

## Context

The pages of the four portals are four Angular applications. What they have in common was copied from one to the next:
languages, dates, sorted tables, plannings, maps, light and dark, and the
styles. Copies drift apart: the map button of one portal read
its venue's name out, the other did not; a value named in a refusal showed in one portal only. Each had an installation
of its own too, so the same Angular four times, with four lists of versions to keep safe.

## Decision

- **One installation.** Each portal is one npm package, its pages included, in the workspace at the root
  ([0008](0008-node-portals.md) had the pages in packages of their own). One lock file, one version of Angular.
- **pta-webui-kit** holds the code the pages share, with its tests. It is source, neither built nor published: each portal
  compiles what it uses, so that its first download holds nothing more.
- **Found by its path** (`paths` of `tsconfig.json`), not as an npm package: Angular leaves packages uncompiled when it
  builds tests, and a component would not work there.
- **It has no words of its own.** Each portal gives its dictionaries to the kit (`speaks`), and the kit says what it has to
  from them: a business's own wording holds there too.
- **The styles come in layers**: colours, light and dark (`tokens`) and the plain page (`base`) for the four; what the
  offices look like (`office`, `header`), and a business's own header (`business-header`), for those that have it. A
  portal's own styles come after, and say only what is particular to it.
- **What is shared is what is the same.** The pages, the dictionaries and the look of the customers' site stay each
  portal's own: its buttons, notices and page titles are written once, in its own `_site.scss`.

## Consequences

- A change in the kit tests and deploys the four portals.
- Angular is updated for all four at once.
- `npm -w <portal>` means every package under that folder: a package inside a portal's folder would be run with it.
