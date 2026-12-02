-- Preserve category references on archived menus while allowing category names to be reused.
alter table menu_category add column deleted boolean not null default false;
alter table menu_category drop constraint menu_category_name_key;
create unique index menu_category_visible_name_idx
    on menu_category(name) where deleted = false;
