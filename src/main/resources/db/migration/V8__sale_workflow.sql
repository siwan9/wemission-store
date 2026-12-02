alter table sale add column order_number integer;
alter table sale add column status varchar(20) not null default 'COMPLETED';

with numbered as (
    select id, row_number() over (partition by session_id order by created_at, id) as number
    from sale
)
update sale s
set order_number = n.number
from numbered n
where s.id = n.id;

alter table sale alter column order_number set not null;
create unique index sale_session_order_number_idx on sale(session_id, order_number);
alter table sale add constraint sale_status_valid
    check (status in ('COOKING', 'COMPLETED', 'CANCELLED'));
