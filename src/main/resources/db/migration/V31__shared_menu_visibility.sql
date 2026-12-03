alter table menu add column enabled boolean not null default true;

-- Keep products that were selected in at least one camp available globally.
update menu m set enabled = false
where not exists (select 1 from camp_menu cm where cm.menu_id = m.id)
  and exists (select 1 from camp);
