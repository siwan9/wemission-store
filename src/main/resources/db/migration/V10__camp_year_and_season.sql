alter table camp add column camp_year integer;
alter table camp add column season varchar(10);

alter table camp add constraint camp_year_range check (camp_year between 2000 and 2099);
alter table camp add constraint camp_season_valid
    check (season in ('SPRING', 'SUMMER', 'AUTUMN', 'WINTER'));

-- Keep older camp names intact while grouping names that already contain a year and season.
update camp
set camp_year = case
        when length(substring(name from '^([0-9]{2,4})년')) = 2
            then 2000 + substring(name from '^([0-9]{2,4})년')::integer
        else substring(name from '^([0-9]{2,4})년')::integer
    end,
    season = case
        when name like '%봄 캠프%' then 'SPRING'
        when name like '%여름 캠프%' then 'SUMMER'
        when name like '%가을 캠프%' then 'AUTUMN'
        when name like '%겨울 캠프%' then 'WINTER'
    end
where substring(name from '^([0-9]{2,4})년') is not null
  and (name like '%봄 캠프%' or name like '%여름 캠프%'
    or name like '%가을 캠프%' or name like '%겨울 캠프%')
  and (length(substring(name from '^([0-9]{2,4})년')) = 2
    or substring(name from '^([0-9]{2,4})년')::integer between 2000 and 2099);

create index camp_year_season_idx on camp (camp_year desc, season);
