\set ON_ERROR_STOP on
-- Disposable standalone fixture; use a separate database.
create table students(id int primary key,track_code text);
create table smart_plans(id int primary key,student_id int,scope_type text,plan_type text,review_tier text,status text);
create table smart_plan_phases(id int primary key,plan_id int,status text);
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/rc151_archive_foreign_phases.sql.txt
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/rc151_student_track_changed.sql.txt
create trigger archive_phases after insert or update of plan_type on smart_plans for each row execute function rc151_archive_foreign_phases();
create trigger track_change after update of track_code on students for each row execute function rc151_student_track_changed();
insert into students values (1,'general_hifz');
insert into smart_plans values (1,1,'student','hifz','none','completed');
insert into smart_plan_phases values (1,1,'completed');
update students set track_code='tathbit' where id=1;
DO $$ BEGIN
 if not exists(select 1 from smart_plans where id=1 and plan_type='tathbit' and status='completed') or not exists(select 1 from smart_plan_phases where id=1 and status='archived') then
  raise exception 'BUG-05 baseline not reproduced';
 end if;
 raise notice 'OBSERVED_RUNTIME_RED BUG-05 historical plan reclassified and phase archived';
END $$;
