-- Dev Services only (development and tests): the service's schema. In production it is created with the service's
-- user, see pta-storage/README.md.
create schema if not exists invoicing;
