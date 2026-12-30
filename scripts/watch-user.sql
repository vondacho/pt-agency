-- pta-watch's PostgreSQL user, in the database pta: it reads when unsent events were kept, and the orders to tell the
-- refunds that wait; nothing else, and changes nothing.
create role watch login password ':password';
grant usage on schema booking, invoicing to watch;
grant select (id, kept_at) on booking.outbox to watch;
grant select (data) on invoicing.orders to watch;
