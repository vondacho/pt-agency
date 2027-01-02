# Architecture decisions

The decisions that made Operhythm one platform for several movement professionals' businesses, December 2026. Each
record says what was decided, why, and what follows from it; a later decision that changes one supersedes it by a new
record.

| # | Decision | Status |
|---|---|---|
| [0001](0001-shared-services-tenant-per-record.md) | Shared services, every record names its business | Accepted |
| [0002](0002-registry-and-portals-by-host.md) | A registry of businesses; portals find their business by host | Accepted |
| [0003](0003-three-portals-per-business.md) | Three portals per business, and the operator's console | Accepted |
| [0004](0004-one-sign-in-organizations.md) | One sign-in for the platform, a business per Keycloak organization | Superseded by 0010 |
| [0005](0005-stripe-connect-direct-charges.md) | Stripe Connect: each business paid on its own account | Accepted |
| [0006](0006-health-data-anamnesis.md) | Clients' training profiles are health data, kept per business | Accepted |
| [0007](0007-postgresql-documents.md) | PostgreSQL, each aggregate a JSONB document | Accepted |
| [0008](0008-node-portals.md) | The portals are Node servers in front of their Angular apps | Accepted |
| [0009](0009-nats-jetstream-events.md) | Domain events on NATS JetStream | Accepted |
| [0010](0010-zitadel-project-roles.md) | Zitadel instead of Keycloak: a business's roles are project roles | Accepted |
| [0011](0011-invitations-and-emails.md) | Invitations: one-time links, and e-mails sent by a service | Accepted |
| [0012](0012-gifts.md) | Gifts: a pass or a subscription, by a one-time link | Accepted |
| [0013](0013-rewards.md) | Rewards for clients who bring new clients | Accepted |
| [0014](0014-equipment.md) | The business's equipment, counted by kind | Accepted |
| [0015](0015-acceptance-tests.md) | Behaviour specified by scenarios, run as acceptance tests | Accepted |
| [0017](0017-alerts.md) | Alerts: a watcher of our own inside, a check from the outside | Accepted |
| [0018](0018-known-callers.md) | The services answer the callers they know | Accepted |
| [0019](0019-closed-accounts.md) | A client's account is closed, not deleted | Accepted |
| [0020](0020-shared-webui-kit.md) | The portals' pages share a kit | Accepted |
| [0021](0021-a-client-takes-their-data-away.md) | A client takes their data away | Accepted |
| [0022](0022-a-second-factor.md) | A second factor: asked by portal, checked twice | Accepted |
