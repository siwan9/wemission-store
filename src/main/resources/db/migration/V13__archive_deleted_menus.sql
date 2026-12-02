-- Keep menu rows referenced by past sale lines while removing them from future sales.
alter table menu add column deleted boolean not null default false;
create index menu_visible_category_idx on menu(category_id, id) where deleted = false;
