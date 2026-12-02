alter table menu_category add column sort_order bigint;
update menu_category set sort_order = id;
alter table menu_category alter column sort_order set not null;

alter table menu add column sort_order bigint;
update menu set sort_order = id;
alter table menu alter column sort_order set not null;

create index menu_category_display_order_idx
    on menu_category(sort_order, id) where deleted = false;
create index menu_display_order_idx
    on menu(category_id, sort_order, id) where deleted = false;
