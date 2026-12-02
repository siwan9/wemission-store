-- Reverse V3 while preserving rows, constraints, indexes and identity sequences.
-- Skip tables already in camp_store and fail safely if both copies exist.
do $$
declare
    table_name text;
    public_exists boolean;
    app_exists boolean;
begin
    foreach table_name in array array['menu', 'business_day', 'sale', 'sale_line'] loop
        select to_regclass(format('public.%I', table_name)) is not null
          into public_exists;
        select to_regclass(format('camp_store.%I', table_name)) is not null
          into app_exists;

        if public_exists and app_exists then
            raise exception 'Both public.% and camp_store.% exist; refusing to overwrite either table', table_name, table_name;
        elsif public_exists then
            execute format('alter table public.%I set schema camp_store', table_name);
        end if;
    end loop;
end $$;
