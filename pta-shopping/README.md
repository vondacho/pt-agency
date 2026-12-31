# pta-shopping
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/ci-shopping.yml/badge.svg)
The articles of each business: sessions, appointments, subscriptions and passes, with what each gives access to.
Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)); a
business never sees another's articles but those offered to businesses, and an article's name is unique within its business,
those no longer on sale included. In dev and test,
`DevSeed` writes Fabien Gérard's catalogue (personal training, and two trials: "Trial week" for his group courses,
"Personal training trial", one session at 20) and Lucia Núñez's (Zumba classes and cards, and "Cours d'essai", her
trial).

**On sale** between two days, or for good. Closing an article (`DELETE`) makes yesterday its last day: it is no longer sold,
from now on, and stays readable for those who hold it; one that ended before keeps its days. `?force=true` removes it.

**A trial**: a pass whose profile has the tag `TRIAL` (e.g. one class, at a reduced price) lets someone try the
business; pta-customer sells it to newcomers only, and the shop of pta-customers-portal shows it first, to them only.

**A programme**: an article whose profile has the tag `PROGRAM` names the template it sells (`program`, one of the
business's programme templates in pta-training); no other article names one (problem `ProgramInvalid`). Bought online
only, the customer then gets their own copy of the template (pta-invoicing, pta-training). Lucia's dev catalogue sells
"Programme Dance fit" (CHF 39).

**A product**: an article whose profile has the tag `PRODUCT` is a physical product (a drink, equipment…), paid online
and collected at the studio (pta-invoicing). No stock is counted: `soldOut` (`true`: shown in the shop, not sold) is
switched by hand; a change (`PUT`) without it keeps it, and no other article is ever sold out. Lucia's dev catalogue
sells a bottle, and a T-shirt that is sold out.

**A digital product**: an article whose profile has the tag `DIGITAL`, paid online and opened in the customer's account
(pta-invoicing, pta-customers-portal). It gives access to its `contents`, at most 20, in order: files kept with it (PDF,
MP3, M4A, MP4, JPEG, PNG or WebP, at most 25 MB each, their type told by their first bytes) and links to videos hosted
elsewhere (https). A change (`PUT`) of the article never touches them; what is added or removed later is so for those
who bought it too. Until it has contents, it is not sold.

| | |
|---|---|
| `POST /articles/{id}/contents/files?name=&title=` (body: the file) | adds a file; titled by its name by default |
| `POST /articles/{id}/contents/links` (`title`, `url`) | adds a link |
| `GET`/`DELETE /articles/{id}/contents/{content}` | a file's bytes; takes a file or a link off |

**A pack of exercises**: an article whose profile has the tag `EXERCISES` names the pack it sells (`pack`, one of the
business's packs in pta-training); no other article names one (problem `PackInvalid`). Paid online, the customer then
opens its exercises in their account. Lucia's dev catalogue sells one of each: a warm-up in video, "Latin cardio".

**To whom**: `market` says to whom a product, a digital product or a pack is offered: the business's own customers
(`clients`, true by default, at the article's `price`) and the other businesses (`businessPrice`; null: not offered to
them). A pack has no business price here: businesses buy it from pta-training's marketplace. A change (`PUT`) without
`market` keeps it; it says nothing of other articles. `GET /articles/offers` lists what the other businesses offer today,
each with its `seller`, its price and the titles of what a digital product `holds` (nothing to open: not listed). Lucia's
dev catalogue offers the bottle (CHF 16) and the warm-up video (CHF 40).

**Its name**: an article has one, without the spaces around it; without, it is refused (400 `NameMissing`).

**Translations**: an article has words of its own, and may have others by language, as typed (`translations: {"en": {"name": …,
"description": …, "objectives": […], "level": …, "prerequisites": …, "whatToBring": …}}`; the objectives replace all of its own); what is not translated is shown in its own words. A
change (`PUT`) without `translations` keeps them, `{}` removes them. The own name alone is unique, searched by, and
copied to sessions, orders and payments.

## Tests

`AcceptanceTest` runs the scenarios of `src/test/resources/features` through the API, and writes
`target/cucumber/pta-shopping.html`: what is on sale, what a pass opens, products, digital products, offers between
businesses. `ContractTest` checks that the service answers what [its examples](doc/examples.yaml) say: Microcks plays them
in the other services' scenarios ([why](../docs/architecture/0015-acceptance-tests.md)).

`ShoppingIT` tells a short story from outside, on what is deployed: with `mvn verify` the Java package, with
`mvn verify -Dnative -Dquarkus.native.container-build=true` the native executable ([when](../README.md#run-locally)). A new
table needs its line there.

## Storage

PostgreSQL, schema `shopping` (see [pta-storage](../pta-storage/README.md)): `article`, an article as a JSONB
document (its name unique within the business, the index created once no two are the same), and `article_file`, a digital product's file as `bytea`. In production: `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`), `PTA_SHOPPING_DB_USER`,
`PTA_SHOPPING_DB_PASSWORD`. `mvn verify -Pmongodb` builds and tests the MongoDB adapter instead.
