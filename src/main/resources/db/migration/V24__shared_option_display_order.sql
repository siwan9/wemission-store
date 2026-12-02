alter table menu_option add column sort_order bigint;

update menu_option set sort_order = id;

alter table menu_option alter column sort_order set not null;

create index menu_option_shared_display_order_idx
    on menu_option(sort_order, id) where menu_id is null;
