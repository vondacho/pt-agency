# 0004 One sign-in for the platform, a business per Keycloak organization

**Status:** Superseded by [0010](0010-zitadel-project-roles.md) (2026-12-16); accepted 2026-12-04 (replaces the plan of a realm per business)

## Context

A coach may work for several businesses with one login and one agenda; staff of one business must be nobody at
another; a customer is a participant of each business on its own.

## Decision

One Keycloak realm for the platform. Each business is an **organization** (alias = its slug) whose groups are the
roles it gives: `owner` (its money and settings; staff too), `staff`, `coach`. The portals ask for the scope
`organization:*` and read the claim `organization` (`{"luisa-castaneda": {"groups": ["/owner", "/coach"]}}`);
pta-common's `BusinessRoles` grants the roles of the request's business only, before the HTTP permissions are checked,
and drops these roles granted any other way. A customer account links to its participant per business with the
attribute and claim `customers` (`<slug>/<customer id>`). The realm binds its own browser flow, a single form, as
organizations would otherwise ask for the user name first. The platform's operator has the realm role `operator`.

## Consequences

- pta-console creates a business's organization and groups, and invites its people, through Keycloak's admin API.
- A customer site asks for its business's organization (`organization:<slug>`): the sign-in pages are the business's,
  from the organization's name and attributes (its site, its languages), though customers are not members.
- The coach workspace asks each business the coach works for and merges their days.
- A realm from before the platform is upgraded by hand (pta-auth README); `customer_id` still counts for the legacy
  business.
