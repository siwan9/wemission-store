alter table menu_option alter column menu_id drop not null;

create unique index menu_option_shared_name_price_idx
    on menu_option(name, additional_price) where menu_id is null;

insert into menu_option (menu_id, name, additional_price)
select null, name, additional_price
from menu_option
where menu_id is not null
group by name, additional_price
on conflict (name, additional_price) where menu_id is null do nothing;
