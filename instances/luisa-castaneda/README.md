# Luisa Castañeda · Zumba

Luisa's site: pta-customers-portal with her brand. Nothing of it is in the code; it is all here.

| File | What |
|---|---|
| `application.properties` | her name, languages (fr by default, en, es), her taglines, contact place, LinkedIn |
| `brand/logo.png`, `brand/favicon.png` | the LC logo |
| `brand/banner.jpg` | her photo, in the header (`--banner-position` keeps her face in view) |
| `brand/theme.css` | the logo's colours (purple, lilac, grey), daylight and night, and the header's purple |
| `brand/messages.json` | her wording in fr, en, es: the Zumba welcome, and "Luisa" where the site says "the agency" |

Run it locally: `scripts/dev-all.sh`, then http://luisa-castaneda.localhost:8081 (pta-tenant registers this folder at its start).

In production, a pta-customers-portal serving this business alone gets `PTA_TENANT=<its slug>`, `PTA_BRAND_PROPERTIES=<this folder>/application.properties` and
`PTA_BRAND_ASSETS_DIR=<this folder>/brand`; her Keycloak (pta-auth's image) gets `PTA_BRAND_NAME=Luisa Castañeda`,
`PTA_DEFAULT_LOCALE=fr`, `PTA_BRAND_LOGO_URL=https://<her site>/brand/logo.png` and
`PTA_BRAND_CSS_URL=https://<her site>/brand/theme.css`.

Still to give: her studio's address (`pta.brand.contact.address`), e-mail and phone, her Instagram.
