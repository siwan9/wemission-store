-- 기존 마이그레이션을 수정하지 않고 저장 금액의 음수를 방지한다.
alter table sale add constraint sale_total_nonnegative check (total >= 0);
alter table sale_line add constraint sale_line_price_nonnegative check (price >= 0);
