# pta-training

Each business's **exercise library**, its clients' **training profiles** (anamneses) the library is matched against,
the **programmes** its coaches build from both, and the **marketplace** where businesses share exercises. To come:
selling packs of exercises to businesses, and programmes to customers.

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
  buying a pack holding it); only stored for now, used by the marketplace to come;
- its **author**, the coach's account (set by the coach workspace).

## A training profile (anamnesis)

Health data: see [ADR 0006](../docs/architecture/0006-health-data-anamnesis.md). A client's, in a business: their
goals, level, sessions a week and their length, the equipment they have (body weight always), the conditions to take
care of (the contraindications' words), injuries, medication and notes in their own words, and a health screening of
seven yes/no questions — one yes, a doctor first (`doctorFirst`). The client's **consent** to the processing of these
data is required the first time (its date and wording kept). Each submission is a new version, to review; a coach's
review is another version, completing it (the screening and consent stay the client's) with their notes.

## Sharing

A business shares an exercise by making it `SHARED`: every other business finds it in the marketplace, and either
**uses it as it is** — it shows in its library with its owner, read only, usable in programmes and matched against
clients' profiles; the owner's changes reach it — or **copies it** as its own, pictures included (private, credited
to its source, the copy's to change). Making it private again takes it off the marketplace, not from those using it;
removing it removes it from every library (a programme naming it shows it no longer available). A business stops
using one by removing it from its library. Nothing else of a business is ever read by another: not its private or
for-sale exercises, nor its clients, profiles or programmes.

## A programme

A client's (they see it once it is **assigned**; a draft is the coach's, an archived one is past), or a **template**
(no client) a coach copies for a client. A title, notes for the client, its weeks and start; its sessions (e.g. "A —
lower body", at most 14) repeat over the weeks, each a list of exercises of the business's library (at most 30) with
what to do: sets of reps or of seconds, load ("12 kg", "RPE 7"), tempo, rest and notes. Exercises are referenced, not
copied: a change in the library reaches the programmes; one removed shows as no longer available. Progressing from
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
| `POST /customers/{id}/anamnesis/review` | a coach's review (`coach`, `reviewNotes`, the profile completed): a new version, reviewed |
| `DELETE /customers/{id}/anamnesis` | erases every version |
| `GET /anamneses/to-review` | the latest versions not reviewed, the oldest first |
| `GET /customers/{id}/exercises` | the library as it fits the client: `suitable`, `levelOk`, `equipmentOk`, `flags` |
| `GET /marketplace?q=&level=&equipment=&muscle=&goal=` | the exercises other businesses share, with their `owner`, whether the library `used` it or `copied` it |
| `POST /marketplace/{id}/use`, `POST /marketplace/{id}/copy` (`author`) | uses it as it is; copies it as the library's own |
| `GET /marketplace/{id}/pictures/{name}` | a picture of a shared exercise |
| `GET /programs?customer=&templates=&status=` | a client's programmes, or the templates, or all; the latest changed first |
| `GET /programs/{id}` | one, with the exercises it names as the library has them now |
| `POST /programs`, `PUT /programs/{id}`, `DELETE /programs/{id}` | a new one (a draft, `author` the coach), a change (its client and author stay; `status: ASSIGNED` assigns it), its removal |
| `POST /programs/{id}/copy` | a draft copy for a client (`customer`, `author`), or another template |
| `GET /customers/{id}/programs/followed` | the programmes assigned to the client, with their exercises: what the client sees |

Refusals are problem documents (400, with the reason; 404 unknown in the business).

## Data

MongoDB `pta-training`: `exercise` (one document per exercise, `tenantId` its business), `picture` (the images, as
binaries, `<exercise>/<name>`), `anamnesis` (one document per version, the latest marked), `program` (one document
per programme, its sessions within) and `adoption` (what a business uses or copied of another's). In dev and tests, `DevSeed` writes François Marques' and Luisa Castañeda's
libraries again at each start, Luisa's client Camille's profile (a knee to take care of, a yes to a health question),
to review, Luisa's template "Dance fit, 4 weeks" and Alice's programme at François' "Strong back, 6 weeks".

## Run

`mvn quarkus:dev` (port 8089; or `scripts/dev-all.sh`). In production: `PTA_TRAINING_MONGODB_URL`.
