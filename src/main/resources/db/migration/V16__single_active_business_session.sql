-- Keep the most recently created open session when older data has multiple open sessions.
update business_session
set closed = true
where business_date is not null
  and closed = false
  and id <> (
      select id
      from business_session
      where business_date is not null and closed = false
      order by id desc
      limit 1
  );

create unique index one_active_business_session_idx
    on business_session ((1))
    where business_date is not null and closed = false;
