-- The passes charged for sessions the business cancelled before pta-booking 0.24.0, which did not give them back. It
-- only reads. In the database pta, as a user who reads the schemas customer and booking:
--
--   psql -d pta -f scripts/passes-charged-for-cancelled-sessions.sql
--
-- One line per pass, with how many sessions to give back at most: a session removed after it took place is among them
-- too, and nothing kept says which. Unlimited subscriptions are left out: they lost nothing. The online payments are
-- not here: see query 2.
begin read only;

-- 1. passes
select c.tenant_id                                    as business,
       c.data->>'firstName'                           as first_name,
       c.data->>'lastName'                            as last_name,
       s.pass->>'id'                                  as pass,
       s.pass->>'validTo'                             as valid_to,
       count(*)                                       as sessions_no_longer_there
from customer.customer c
cross join lateral jsonb_array_elements(c.data->'subscriptions') as s(pass)
cross join lateral jsonb_array_elements_text(coalesce(s.pass->'charges', '[]')) as charge(session)
where s.pass->>'quotaMax' is not null
  and not exists (select from booking.session b where b.tenant_id = c.tenant_id and b.id = charge.session)
group by 1, 2, 3, 4, 5
order by 1, 3, 2;

-- 2. appointments paid online, not refunded, whose session is no longer there
select o.tenant_id as business, o.id as payment_order, o.data->>'customerId' as customer,
       o.data->>'amount' as amount, o.data->>'currency' as currency, o.data->>'paidAt' as paid_at
from invoicing.orders o
where o.data->>'appointment' is not null
  and o.data->>'paidAt' is not null
  and o.data->>'refundedAt' is null
  and not exists (select from booking.session b where b.tenant_id = o.tenant_id and b.id = o.data->>'appointment')
order by 1, 6;

rollback;
