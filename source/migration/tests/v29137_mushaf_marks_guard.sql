\set ON_ERROR_STOP on
-- Isolated fixture, no real student data.
do $roles$ begin
 if not exists(select 1 from pg_roles where rolname='anon') then create role anon; end if;
 if not exists(select 1 from pg_roles where rolname='authenticated') then create role authenticated; end if;
end $roles$;
create table public.recitation_entries(
 id int primary key,student_id int,session_id int,activity_type text,input_method text,
 start_surah int,start_ayah int,end_surah int,end_ayah int,start_page numeric,end_page numeric,
 pages_count numeric,mistakes int,prompts int,selected_surahs int[],teacher_note text,
 selection_data jsonb not null default '{}',evaluation text);
create function public.compute_recitation_scoring() returns trigger language plpgsql as $score$
begin new.evaluation:=case when jsonb_array_length(coalesce(new.selection_data->'over_limit_pages','[]'))>0 then 'repeat' else 'excellent' end; return new; end $score$;
create trigger recitation_scoring_trigger before insert or update of pages_count,mistakes,prompts on public.recitation_entries for each row execute function public.compute_recitation_scoring();
\ir ../manual/v29137_mushaf_marks_guard.sql
\ir ../manual/v29137_mushaf_marks_guard.sql
insert into recitation_entries values(1,1,1,'new_hifz','ayahs',2,1,2,2,2,2,1,1,0,'{}',null,
 '{"over_limit_pages":[2],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000001","base_revision":null,"marks":[{"id":"2:1:1","type":"Mistake","kind":"Word","page":2,"span":1}]}}',null);
update recitation_entries set teacher_note='legacy note',selection_data='{}' where id=1;
do $test$ begin
 if (select selection_data->'mushaf_marks_v1'->>'revision' from recitation_entries where id=1) <> '00000000-0000-0000-0000-000000000001' then raise exception 'legacy lost marks'; end if;
 if (select evaluation from recitation_entries where id=1)<>'repeat' then raise exception 'legacy lost score'; end if;
 begin
  update recitation_entries set mistakes=2,selection_data='{}' where id=1;
  raise exception 'legacy changed counts';
 exception when sqlstate 'PT409' then null; end;
 begin
  update recitation_entries set start_ayah=2,selection_data='{}' where id=1;
  raise exception 'legacy changed range';
 exception when sqlstate 'PT409' then null; end;
end $test$;
-- Explicitly clear marks and limit flags, with the same counters (manual counters).
update recitation_entries set selection_data='{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000002","base_revision":"00000000-0000-0000-0000-000000000001","marks":[]}}' where id=1;
do $test$ begin
 if (select evaluation from recitation_entries where id=1)<>'excellent' then raise exception 'selection-only scoring did not run'; end if;
 if (select jsonb_array_length(selection_data->'mushaf_marks_v1'->'marks') from recitation_entries where id=1)<>0 then raise exception 'clear failed'; end if;
 update recitation_entries set selection_data=selection_data where id=1;
 begin
  update recitation_entries set selection_data=jsonb_set(selection_data,'{mushaf_marks_v1,revision}','"00000000-0000-0000-0000-000000000003"') where id=1;
  raise exception 'stale base accepted';
 exception when sqlstate 'PT409' then null; end;
 begin
  update recitation_entries set selection_data=jsonb_set(selection_data,'{mushaf_marks_v1,version}','2') where id=1;
  raise exception 'future version accepted';
 exception when sqlstate 'PT409' then null; end;
 begin
  update recitation_entries set selection_data=jsonb_set(selection_data,'{over_limit_pages}','[2]') where id=1;
  raise exception 'same revision different content accepted';
 exception when sqlstate 'PT409' then null; end;
end $test$;
insert into recitation_entries(id,activity_type,pages_count,mistakes,prompts,selection_data) values(2,'tilawah',1,0,0,'{}');
select 'v29137 mushaf guard fixture passed';
