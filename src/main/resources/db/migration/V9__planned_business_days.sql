alter table business_session alter column business_date drop not null;

-- Existing sessions keep their dates; missing day cards are prepared without starting sales.
insert into business_session (round_id, day_number)
select r.id, days.day_number
from camp_round r
cross join generate_series(1, 3) as days(day_number)
on conflict (round_id, day_number) do nothing;
