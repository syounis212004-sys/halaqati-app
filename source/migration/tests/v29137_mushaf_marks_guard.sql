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
 selection_data jsonb not null default '{}',evaluation text,scoring_version text,penalty_units numeric,penalty_per_page numeric,safety_percentage numeric,points numeric);
CREATE OR REPLACE FUNCTION public.compute_recitation_scoring()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  m numeric := greatest(coalesce(new.mistakes,0),0);
  pr numeric := greatest(coalesce(new.prompts,0),0);
  pg numeric := greatest(coalesce(new.pages_count,0),0);
  lines numeric := 0;
  pe numeric;
  allowance numeric;
  over_ boolean;
  raw numeric;
  s numeric;
  units numeric;
begin
  begin
    select count(distinct k) into lines
      from jsonb_array_elements_text(coalesce(new.selection_data->'qcf_line_keys','[]'::jsonb)) k;
  exception when others then
    lines := 0;
  end;
  if coalesce(lines,0) <= 0 then lines := pg * 15; end if;

  new.scoring_version := 'v7';
  units := m + pr / 4.0;
  new.penalty_units := round(units,2);

  if pg <= 0 or lines <= 0 then
    new.penalty_per_page := null;
    new.evaluation := 'not_rated';
    new.safety_percentage := 0;
    new.points := 0;
    return new;
  end if;

  pe := lines / 15.0;
  allowance := greatest(1, ceil(pe - 0.000000001));
  over_ := m > allowance or pr > 2 * allowance
    or (case when jsonb_typeof(new.selection_data->'over_limit_pages') = 'array' then jsonb_array_length(new.selection_data->'over_limit_pages') > 0 else false end);
  raw := 100 - (15 * (20 * m + 5 * pr)) / lines;
  s := greatest(0, least(100, case when over_ then least(raw, 69.9) else raw end));

  new.safety_percentage := round(s,1);
  new.penalty_per_page := round(units / pg, 3);
  new.evaluation := case when over_ then 'repeat' when new.safety_percentage >= 90 then 'excellent' when new.safety_percentage >= 80 then 'very_good' when new.safety_percentage >= 70 then 'good' else 'repeat' end;
  new.points := greatest(round(pg - units * 0.25, 2), 0);
  return new;
end $function$;
create trigger recitation_scoring_trigger before insert or update of pages_count,mistakes,prompts on public.recitation_entries for each row execute function public.compute_recitation_scoring();
\ir ../manual/v29137_mushaf_marks_guard.sql
\ir ../manual/v29137_mushaf_marks_guard.sql
insert into recitation_entries(id,student_id,session_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,mistakes,prompts,selected_surahs,teacher_note,selection_data,evaluation) values(1,1,1,'new_hifz','ayahs',2,1,2,2,2,2,1,1,0,'{}',null,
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
 if (select evaluation from recitation_entries where id=1)<>'very_good' then raise exception 'selection-only scoring did not run'; end if;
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

-- A fractional and reversed page range must include its integer boundary pages.
insert into recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) values
(3,'new_hifz',470.5,471,1,1,0,
 '{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000010","base_revision":null,"marks":[{"id":"40:1:1","type":"Mistake","kind":"Word","page":470,"span":1}]}}'),
(4,'new_hifz',471.5,470.5,1,1,0,
 '{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000011","base_revision":null,"marks":[{"id":"40:1:1","type":"Mistake","kind":"Word","page":472,"span":1}]}}');
do $test$ begin
 begin
  insert into recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) values
  (5,'new_hifz',470.5,471,1,1,0,'{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000012","base_revision":null,"marks":[{"id":"40:1:1","type":"Mistake","kind":"Word","page":469,"span":1}]}}');
  raise exception 'out-of-range fractional mark accepted';
 exception when sqlstate '22023' then null; end;
 begin
  update recitation_entries set activity_type='tilawah',selection_data='{}' where id=3;
  raise exception 'nonempty marks lost on type conversion';
 exception when sqlstate 'PT409' then null; end;
 -- Empty revision survives a legacy note-only update, then permits a legitimate range change.
 update recitation_entries set teacher_note='after clear',selection_data='{}' where id=1;
 if (select selection_data->'mushaf_marks_v1'->>'revision' from recitation_entries where id=1) is distinct from '00000000-0000-0000-0000-000000000002' then
  raise exception 'empty revision lost on note edit';
 end if;
 update recitation_entries set start_page=3,end_page=3,selection_data='{}' where id=1;
 if (select selection_data ? 'mushaf_marks_v1' from recitation_entries where id=1) then raise exception 'empty contract not removed on range edit'; end if;
 begin
  update recitation_entries set selection_data='{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000003","base_revision":"00000000-0000-0000-0000-000000000002","marks":[]}}' where id=1;
  raise exception 'stale revision resurrected after leaving empty contract';
 exception when sqlstate 'PT409' then null; end;
end $test$;
insert into recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) values
(6,'new_hifz',470,471,1,0,0,'{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000020","base_revision":null,"marks":[]}}'),
(7,'new_hifz',470,471,1,0,0,'{"over_limit_pages":[470],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000021","base_revision":null,"marks":[]}}');
update recitation_entries set activity_type='tilawah',selection_data='{}' where id=6;
do $test$ begin
 if not exists(select 1 from recitation_entries where id=6 and activity_type='tilawah' and not (selection_data ? 'mushaf_marks_v1')) then raise exception 'empty contract blocked tilawah conversion'; end if;
 begin
  update recitation_entries set start_page=469,selection_data='{}' where id=7;
  raise exception 'historical over-limit flags lost';
 exception when sqlstate 'PT409' then null; end;
 begin
  insert into recitation_entries(id,activity_type,pages_count,mistakes,prompts,selection_data) values(8,'new_hifz',1,0,0,'{"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"00000000-0000-0000-0000-000000000022","base_revision":null,"marks":[]}}');
  raise exception 'missing over-limit array accepted';
 exception when sqlstate 'PT409' then null; end;
end $test$;

select 'v29137 mushaf guard fixture passed';
