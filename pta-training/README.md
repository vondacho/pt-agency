# pta-training

Each business's **exercise library**: the exercises its coaches write, illustrate and use. To come (see the plan):
clients' anamneses, personalised programs, sharing and selling exercises between businesses (the marketplace).

## An exercise

- its **name**, **description** and **instructions** (one step per line) in the languages it is written in (`fr`,
  `en`, `de`, `es`, `pt`; a name in one language at least);
- its **demonstration**: up to 6 **pictures** stored with it (JPEG, PNG or WebP, at most 5 MB each, their first bytes
  checked against their type) and a **video linked** (YouTube or Vimeo, https): no video is hosted;
- what it is, in a fixed vocabulary (`GET /platform/vocabulary`): its **level** (beginner, intermediate, advanced),
  **muscles**, **movements**, **equipment** needed (none: body weight), **goals**, and the **contraindications**
  (knee, lower back, pregnancy, high blood pressure…) it may not suit — a client's anamnesis will name their conditions
  with the same words, to flag it for them;
- who may use it (**visibility**): `PRIVATE` (its business), `SHARED` (every business, free), `FOR_SALE` (businesses
  buying a pack holding it); only stored for now, used by the marketplace to come;
- its **author**, the coach's account (set by the coach workspace).

## API

Every call names its business (`X-PTA-Tenant`); `/platform/` calls do not.

| | |
|---|---|
| `GET /exercises?q=&level=&equipment=&muscle=&goal=&visibility=` | the library, by name; `q`: words of its name (any language), `level`: at most this level, `equipment` (repeated): the equipment there is — only exercises needing nothing else |
| `GET /exercises/{id}`, `POST /exercises`, `PUT /exercises/{id}`, `DELETE /exercises/{id}` | one exercise; a change keeps its author and pictures; removing it removes its pictures |
| `POST /exercises/{id}/pictures` (body: the image, `Content-Type` its type), `GET`/`DELETE /exercises/{id}/pictures/{name}` | its pictures |
| `GET /platform/vocabulary` | the words exercises are described with |

Refusals are problem documents (400, with the reason; 404 unknown in the business).

## Data

MongoDB `pta-training`: `exercise` (one document per exercise, `tenantId` its business) and `picture` (the images, as
binaries, `<exercise>/<name>`). In dev and tests, `DevSeed` writes François Marques' and Luisa Castañeda's libraries
again at each start.

## Run

`mvn quarkus:dev` (port 8089; or `scripts/dev-all.sh`). In production: `PTA_TRAINING_MONGODB_URL`.
