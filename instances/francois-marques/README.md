# François Marques · personal trainer

François's site: pta-customers-portal with his brand. He has moved to Portugal: Portuguese first, then French, German and
English. Nothing of it is in the code; it is all here. The plan and the proposal: the "PT Agency for François
Marques" plan (phases 1 to 6).

| File | What |
|---|---|
| `application.properties` | his name, languages, motto ("Investis dans ta santé") and line per language, contact e-mail |
| `brand/logo.svg` | his logo (from my-personal-trainer.ch), on a white plate in the header |
| `brand/favicon.png` | his "MY" icon |
| `brand/banner-1.jpg` … `banner-7.jpg` | the header's pictures, from his site, fading into each other every 6 seconds, François alone and groups in turn (`pta.brand.banner-positions` keeps his face, or the group, in view); a corner button shows the whole picture |
| `brand/theme.css` | his logo's teal, daylight and night, and a teal-ink header |
| `brand/messages.json` | his wording in pt, fr, de, en: his coaching in the welcome, "François" where the site says "the agency" |

Run it locally: `scripts/dev-all.sh`, then http://francois-marques.localhost:8081 (pta-tenant registers this folder at its start).

Payments: prices in euros (`pta.brand.currency=EUR`); his pta-invoicing gets `PTA_PAYMENT_CURRENCY=eur` and his
Stripe keys (`STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`). In his Stripe Dashboard, enable cards, **MB WAY** and
**Multibanco** (Settings → Payment methods): the checkout offers what is enabled there.

In production, a pta-customers-portal serving this business alone gets `PTA_TENANT=<its slug>`, `PTA_BRAND_PROPERTIES=<this folder>/application.properties` and
`PTA_BRAND_ASSETS_DIR=<this folder>/brand`; his Keycloak (pta-auth's image) gets `PTA_BRAND_NAME=François Marques`,
`PTA_DEFAULT_LOCALE=pt`, `PTA_BRAND_LOGO_URL=https://<his site>/brand/logo.svg` and
`PTA_BRAND_CSS_URL=https://<his site>/brand/theme.css`.

To confirm with François: his Portuguese phone number and e-mail (the site's are Swiss: contact@my-personal-trainer.ch),
his domain, his social links, and his texts proofread in each language.
