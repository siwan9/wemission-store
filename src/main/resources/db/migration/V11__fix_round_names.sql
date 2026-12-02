-- Keep the imported business history label, and number the regular camp rounds by creation order.
update camp_round r
set name = '__round_numbering_' || r.id
from camp c
where c.id = r.camp_id
  and c.name <> '기존 기록';

with numbered as (
    select r.id,
           row_number() over (partition by r.camp_id order by r.id) as round_number
    from camp_round r
    join camp c on c.id = r.camp_id
    where c.name <> '기존 기록'
)
update camp_round r
set name = numbered.round_number || '차 캠프'
from numbered
where r.id = numbered.id;
