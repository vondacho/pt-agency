# 0006 Clients' training profiles are health data, kept per business

**Status:** Accepted, 2026-12-05

## Context

Coaches build programmes on a client's anamnesis: goals and habits, but also injuries, conditions, medication and a
health screening (in the spirit of the PAR-Q). These are health data: a special category of personal data under the
Swiss nLPD and the GDPR, processed only with the client's explicit consent, for a stated purpose, by those who need
them, and erased on request.

## Decision

- **pta-training** holds anamneses, per business (`tenantId`, like every record): a client's profile in one business
  is never seen from another, nor in the marketplace, reports or the operator's console.
- **Consent first.** The client fills it in on the business's site (pta-www) and must consent, the first time, to the
  processing of these data for adapting their training; the consent's date and wording (`health-data-2026-12`) are kept
  with each version. A new wording asks for it again.
- **Who sees it.** The client (their own only: pta-www asks for the customer id of their token, never one of the
  request), and the coaches of the business (pta-workspace, `coach` role; in another business only if they coach
  there). The coaches' notes are theirs: pta-www does not show them. Staff (back office) do not see it.
- **Versions.** Each submission and each coach's review is a new version: what was known when a programme was built
  stays known. The client's screening answers stay theirs; a coach completes the rest.
- **A doctor first.** A yes to a health question is shown to the client (ask a doctor before training harder) and
  flagged to the coach. The platform gives no medical advice.
- **Erasure.** The client erases their profile, every version, from the site: their consent withdrawn. Closing their
  account erases it too, whoever closes it ([0019](0019-closed-accounts.md)).

## Consequences

- pta-customer has the profile erased when an account is closed, and asks again until pta-training answered; it can read
  none. Removing a customer without closing their account (`DELETE /customers/{id}`, which no portal does) erases nothing.
- Backups and logs must not hold anamneses longer than the business keeps them; the database's encryption at rest is
  expected in production (PostgreSQL since [0007](0007-postgresql-documents.md)).
- The exercises' contraindications and the anamnesis's conditions share one vocabulary, so the library is flagged for
  each client (pta-training's `GET /customers/{id}/exercises`).
