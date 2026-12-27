# pta-shopping
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/shopping.yml/badge.svg)
The articles of each business: sessions, appointments, subscriptions and passes, with what each gives access to.
Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)); a
business never sees another's articles, and an article's name is unique within its business. In dev and test,
`DevSeed` writes François Marques' catalogue (personal training, and two trials: "Trial week" for his group courses,
"Personal training trial", one session at 20) and Luisa Castañeda's (Zumba classes and cards, and "Cours d'essai", her
trial).

**A trial**: a pass whose profile has the tag `TRIAL` (e.g. one class, at a reduced price) lets someone try the
business; pta-customer sells it to newcomers only, and the shop of pta-customers-portal shows it first, to them only.

**A programme**: an article whose profile has the tag `PROGRAM` names the template it sells (`program`, one of the
business's programme templates in pta-training); no other article names one (problem `ProgramInvalid`). Bought online
only, the customer then gets their own copy of the template (pta-invoicing, pta-training). Luisa's dev catalogue sells
"Programme Dance fit" (CHF 39).

**A product**: an article whose profile has the tag `PRODUCT` is a physical product (a drink, equipment…), paid online
and collected at the studio (pta-invoicing). No stock is counted: `soldOut` (`true`: shown in the shop, not sold) is
switched by hand; a change (`PUT`) without it keeps it, and no other article is ever sold out. Luisa's dev catalogue
sells a bottle, and a T-shirt that is sold out.

**Translations**: an article has words of its own, and may have others by language, as typed (`translations: {"en": {"name": …,
"description": …, "objectives": […], "level": …, "prerequisites": …, "whatToBring": …}}`; the objectives replace all of its own); what is not translated is shown in its own words. A
change (`PUT`) without `translations` keeps them, `{}` removes them. The own name alone is unique, searched by, and
copied to sessions, orders and payments.

## Storage

PostgreSQL, schema `shopping` (see [pta-storage](../pta-storage/README.md)): `article`, an article as a JSONB
document. In production: `PTA_POSTGRESQL_HOST` (`_PORT`, `_DATABASE`), `PTA_SHOPPING_DB_USER`,
`PTA_SHOPPING_DB_PASSWORD`. `mvn verify -Pmongodb` builds and tests the MongoDB adapter instead.
