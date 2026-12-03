create table store_receipt_account (
    id smallint primary key check (id = 1),
    bank varchar(60) not null default '',
    account_number varchar(80) not null default '',
    holder varchar(60) not null default ''
);

insert into store_receipt_account (id, bank, account_number, holder)
select 1, receipt_bank, receipt_account_number, receipt_account_holder
from camp
where receipt_bank <> '' and receipt_account_number <> '' and receipt_account_holder <> ''
order by id desc
limit 1;

insert into store_receipt_account (id, bank, account_number, holder)
values (1, '', '', '')
on conflict (id) do nothing;
