alter table sale_line add column id bigint;
create sequence sale_line_id_seq;
update sale_line set id = nextval('sale_line_id_seq');
alter table sale_line alter column id set default nextval('sale_line_id_seq');
alter table sale_line alter column id set not null;
alter table sale_line drop constraint sale_line_pkey;
alter table sale_line add primary key (id);
alter sequence sale_line_id_seq owned by sale_line.id;
create index sale_line_sale_idx on sale_line(sale_id, id);
