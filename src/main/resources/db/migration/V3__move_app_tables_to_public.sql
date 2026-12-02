-- Preserve rows, constraints, indexes and owned identity sequences.
-- Flyway history remains in camp_store. A target name collision fails safely.
alter table camp_store.menu set schema public;
alter table camp_store.business_day set schema public;
alter table camp_store.sale set schema public;
alter table camp_store.sale_line set schema public;

-- Spring connects as the table owner. No direct browser Data API access is needed.
-- With no policies, RLS blocks rows for non-owner roles such as anon/authenticated.
alter table public.menu enable row level security;
alter table public.business_day enable row level security;
alter table public.sale enable row level security;
alter table public.sale_line enable row level security;
