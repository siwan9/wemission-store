alter table menu add column stock_managed boolean not null default false;
alter table menu add column stock_quantity integer not null default 0
    check (stock_quantity >= 0);

create table sale_inventory (
    sale_id varchar(36) not null references sale(id) on delete cascade,
    menu_id bigint not null references menu(id),
    quantity integer not null check (quantity > 0),
    primary key (sale_id, menu_id)
);
