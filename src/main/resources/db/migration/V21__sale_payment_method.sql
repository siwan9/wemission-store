alter table sale add column payment_method varchar(20) not null default 'UNSPECIFIED';

alter table sale add constraint sale_payment_method_valid
    check (payment_method in ('ACCOUNT_TRANSFER', 'CASH', 'UNSPECIFIED'));
