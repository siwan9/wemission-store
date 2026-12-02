alter table sale drop constraint sale_status_valid;
alter table sale add constraint sale_status_valid
    check (status in ('COOKING', 'COMPLETED', 'PICKED_UP', 'CANCELLED'));
