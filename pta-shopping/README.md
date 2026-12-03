# pta-shopping
![build workflow](https://github.com/vondacho/pt-agency/actions/workflows/shopping.yml/badge.svg)
The articles of each business: sessions, appointments, subscriptions and passes, with what each gives access to.
Every call names its business in the `X-PTA-Tenant` header (see [pta-common](../pta-common/README.md#tenants)); a
business never sees another's articles, and an article's name is unique within its business. In dev and test,
`DevSeed` writes François Marques' catalogue (personal training) and Luisa Castañeda's (Zumba classes and cards).
