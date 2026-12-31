# pta-training
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-training.yml/badge.svg)

Each business's **exercise library**, its clients' **training profiles** (anamneses) the library is matched against,
the **programmes** its coaches build from both, and the **marketplace** where businesses share exercises and sell
packs of them, and the programme templates the business sells to its customers.

## An exercise

- its **name**, **description** and **instructions** (one step per line) in the languages it is written in (`fr`,
  `en`, `de`, `es`, `pt`; a name in one language at least);
- its **demonstration**: up to 6 **pictures** stored with it (JPEG, PNG or WebP, at most 5 MB each, their first bytes
  checked against their type) and a **video linked** (YouTube or Vimeo, https): no video is hosted;
- what it is, in a fixed vocabulary (`GET /platform/vocabulary`): its **level** (beginner, intermediate, advanced),
  **muscles**, **movements**, **equipment** it needs, all of it (none: body weight), **goals**, and the **contraindications**
  (knee, lower back, pregnancy, high blood pressure…) it may not suit — a client's anamnesis will name their conditions
  with the same words, to flag it for them;
- who may use it (**visibility**): `PRIVATE` (its business), `SHARED` (every business, free), `FOR_SALE` (businesses
  buying a pack holding it);
- its **author**, the coach's account (set by the coach workspace).

## A training profile (anamnesis)

Health data: see [ADR 0006](../docs/architecture/0006-health-data-anamnesis.md). A client's, in a business: their
goals, level, sessions a week and their length, the equipment they have (body weight always), the conditions to take
care of (the contraindications' words), injuries, medication and notes in their own words, and a health screening of
seven yes/no questions — one yes, a doctor first (`doctorFirst`). The client's **consent** to the processing of these
data is required the first time (its date and wording kept). Each submission is a new version, to review; a coach's
review is another version, completing it (the screening and consent stay the client's) with their notes. A review of a
profile the client changed meanwhile is refused: the coach reads the new one first.

When the client's account is closed, pta-customer has the profile erased, every version of before then
(`POST /customers/{id}/closure` with `{"before": "…"}`); two years later, all that is left, their programmes too
(`POST /customers/{id}/erasure`). That is all it may ask here ([0019](../docs/architecture/0019-closed-accounts.md)).

## Sharing

A business shares an exercise by making it `SHARED`: every other business finds it in the marketplace, and either
**uses it as it is** — it shows in its library with its owner, read only, usable in programmes and matched against
clients' profiles; the owner's changes reach it — or **copies it** as its own, pictures included (private, credited
to its source, the copy's to change). Making it private again takes it off the marketplace, not from those using it;
removing it removes it from every library (a programme naming it shows it no longer available). A business stops
using one by removing it from its library. Nothing else of a business is ever read by another: not its private or
for-sale exercises, nor its clients, profiles or programmes.

## Selling packs

A business sells its `FOR_SALE` exercises in **packs**: a title and description (platform languages), the exercises
(its own, for sale only), a price (> 0, two decimals at most) in its currency; `DRAFT`, `PUBLISHED` (needs exercises
and a price) or `WITHDRAWN`. A pack sold is never removed, only withdrawn. Another business buys one through
pta-invoicing (Stripe Checkout, paid to the seller), which then grants it a **licence**: the pack's exercises as they
were then, in its library from that day — read only, by reference (the seller's changes reach them), pictures
included, kept even if the pack is withdrawn, and not removable. A business never buys its own pack, nor one twice.

**What is sold stays**: an exercise bought in a pack, by a business or a customer, is never removed, only made private; one
in a pack on offer stays for sale until it leaves the pack or the pack is withdrawn (409, with a `code`). A payment for a
pack or a programme none of whose exercises is left is refused for good (422, `NothingLeft`): pta-invoicing refunds it.

**To customers**: a business also sells a pack in its own shop, by an article naming it (pta-shopping, `EXERCISES`), at
the article's price. Once paid (pta-invoicing), the customer opens its exercises in their account, for good: those of
the pack that day, as the library has them now. The pack need not be published: that is for other businesses.

## A programme

A client's (they see it once it is **assigned**; a draft is the coach's, an archived one is past), or a **template**
(no client) a coach copies for a client. A title, notes for the client, its weeks and start; its sessions (e.g. "A —
lower body", at most 14) repeat over the weeks, each a list of exercises of the business's library (at most 30) with
what to do: sets of reps or of seconds, load ("12 kg", "RPE 7"), tempo, rest and notes. Exercises are referenced, not
copied: a change in the library reaches the programmes; one removed shows as no longer available, and the programme can
still be changed or archived. Progressing from
week to week is said in the notes for now.

**Matching**: an exercise *suits* a client when it is of their level or below and needs nothing but their equipment; it
is *flagged* with the conditions of theirs it may not suit. Never hidden: the coach decides.

## API

Every call names its business (`X-PTA-Tenant`); `/platform/` calls do not.

| | |
|---|---|
| `GET /exercises?q=&level=&equipment=&muscle=&goal=&visibility=` | the library, by name; `q`: words of its name (any language), `level`: at most this level, `equipment` (repeated): the equipment there is — only exercises needing nothing else |
| `GET /exercises/{id}`, `POST /exercises`, `PUT /exercises/{id}`, `DELETE /exercises/{id}` | one exercise (with its `owner` when used as another business shares it, its `copiedFrom` for a copy); a change keeps its author and pictures (one used is not the library's to change: 400); removing it removes its pictures, or stops using another's |
| `POST /exercises/{id}/pictures` (body: the image, `Content-Type` its type), `GET`/`DELETE /exercises/{id}/pictures/{name}` | its pictures |
| `GET /platform/vocabulary` | the words exercises and profiles are described with (with the health `questions`) |
| `GET /customers/{id}/anamnesis`, `…/history` | the client's current version (404: none), every version the latest first |
| `PUT /customers/{id}/anamnesis` | the client's answers, `consent: true` the first time: a new version, to review |
| `POST /customers/{id}/anamnesis/review` | a coach's review (`coach`, `reviewNotes`, the profile completed; `read`: the `version` and `submittedAt` of the one read, 409 when it is no longer the current one): a new version, reviewed |
| `DELETE /customers/{id}/anamnesis` | erases every version |
| `GET /anamneses/to-review` | the latest versions not reviewed, the oldest first |
| `GET /customers/{id}/exercises` | the library as it fits the client: `suitable`, `levelOk`, `equipmentOk`, `flags` |
| `GET /marketplace?q=&level=&equipment=&muscle=&goal=` | the exercises other businesses share, with their `owner`, whether the library `used` it or `copied` it |
| `POST /marketplace/{id}/use`, `POST /marketplace/{id}/copy` (`author`) | uses it as it is; copies it as the library's own |
| `GET /marketplace/{id}/pictures/{name}` | a picture of a shared exercise |
| `GET /packs`, `POST /packs`, `PUT /packs/{id}`, `DELETE /packs/{id}` | the business's packs; one sold cannot be removed (400: withdraw it) |
| `POST /packs/{id}/sold` (`customer`, `order`) | opens the pack to a customer who bought it (pta-invoicing, once paid); again: the same |
| `GET /customers/{id}/packs` | the packs the customer bought, with their exercises |
| `GET /packs/sales` | who bought its packs (`buyer`, the pack, when) |
| `GET /marketplace/packs` | the packs other businesses publish, with their `seller`, the exercises' names and whether it `held` it |
| `GET /licences`, `POST /licences` (`pack`, `order`) | the packs the business holds; granting one (pta-invoicing, once paid; again: the same) |
| `GET /platform/packs/{id}` | any business's pack, with its `seller` |
| `GET /programs?customer=&templates=&status=` | a client's programmes, or the templates, or all; the latest changed first |
| `GET /programs/{id}` | one, with the exercises it names as the library has them now |
| `POST /programs`, `PUT /programs/{id}`, `DELETE /programs/{id}` | a new one (a draft, or assigned at once with `status: ASSIGNED`; `author` the coach), a change (its client and author stay; `status: ASSIGNED` assigns it), its removal |
| `POST /programs/{id}/copy` | a draft copy for a client (`customer`, `author`), or another template |
| `POST /programs/{id}/sold` (`customer`, `order`) | the customer's own copy of a template they bought (pta-invoicing, once paid), assigned from today; the same order again: the same copy |
| `GET /customers/{id}/programs/followed` | the programmes assigned to the client, with their exercises: what the client sees |

Refusals are problem documents (400, with the reason; 404 unknown in the business; 409 and 422 as things are now).

## Data

PostgreSQL, schema `training` (a row per aggregate, its state a JSONB document, `tenant_id` its business; see
[pta-storage](../pta-storage/README.md)): `exercise`, `picture` (the images, as `bytea`, per business, exercise and
name), `anamnesis` (a row per version, the latest marked in the same transaction as a new one is added), `program` (one document
per programme, its sessions within), `adoption` (what a business uses or copied of another's), `pack` and `licence`
(what a business bought: the pack, its seller, the exercises, the order), `purchase` (a pack
a customer bought). In dev and tests, `DevSeed` writes Fabien Gérard's and Lucia Núñez's
libraries again at each start, Lucia's client Camille's profile (a knee to take care of, a yes to a health question),
to review, Lucia's template "Dance fit, 4 weeks", Alice's programme at Fabien's "Strong back, 6 weeks", and a
published pack each: Fabien's "Strength basics" (EUR 29) and Lucia's "Latin cardio" (CHF 19).

## Tests

`src/test/resources/features` tells what the service does for its users, in scenarios run through its API
(`target/cucumber/pta-training.html`).
`ContractTest` checks that the service answers what its contract and [its examples](doc/examples.yaml) say: Microcks plays
them in pta-invoicing's scenarios ([why](../docs/architecture/0015-acceptance-tests.md)).

`TrainingIT` tells a short story from outside, on what is deployed: with `mvn verify` the Java package, with
`mvn verify -Dnative -Dquarkus.native.container-build=true` the native executable ([when](../README.md#run-locally)). A new
table needs its line there.

## Run

`mvn quarkus:dev` (port 8089; or `scripts/dev-all.sh`). In production: `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`), `PTA_TRAINING_DB_USER`, `PTA_TRAINING_DB_PASSWORD`.
