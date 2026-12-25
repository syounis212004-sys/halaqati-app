-- Run only in disposable PostgreSQL after loading the baseline guard and 103.
begin;
create temporary table scoped_fixture(activity_type text,input_method text,selection_data jsonb,
 start_page int,end_page int,pages_count numeric,selected_surahs int[],mistakes int,prompts int,
 start_surah int,start_ayah int,end_surah int,end_ayah int,teacher_note text);
create trigger check_marks before insert or update on scoped_fixture for each row execute function public.aa_mushaf_marks_guard_v1();
do $$
declare
 mark jsonb := '{"id":"2:2:1","page":2,"type":"Prompt","kind":"Harakah","span":0,"whole_prompt":true,"dk_index":0,"dk_code":1614,"dk_version":"madina-test"}';
 selection jsonb := '{"over_limit_pages":[],"mushaf_marks_v1":{"scheme":"qcf_v2_saw","version":1,"revision":"12345678-1234-1234-1234-123456789012","base_revision":null,"marks":[]}}';
 bad jsonb;
begin
 insert into scoped_fixture values('new_hifz','pages',jsonb_set(selection,'{mushaf_marks_v1,marks}',jsonb_build_array(mark)),2,2,1,'{}',0,1);
 begin
   insert into scoped_fixture values('new_hifz','pages',jsonb_set(selection,'{mushaf_marks_v1,marks}','[{"id":"2:2:2","page":2,"type":"Mistake","kind":"AyahStart","span":0}]'),2,2,1,'{}',1,0);
   raise exception 'non-initial ayah marker';
 exception when invalid_parameter_value then null; end;
 update scoped_fixture set teacher_note='fixture';
 update scoped_fixture set selection_data=selection_data;
 begin
   update scoped_fixture set selection_data=jsonb_set(selection_data,'{mushaf_marks_v1,marks,0,dk_index}','1');
   raise exception 'revision reused';
 exception when sqlstate 'PT409' then null; end;
 begin
   update scoped_fixture set selection_data=jsonb_set(selection_data,'{mushaf_marks_v1,revision}','"12345678-1234-1234-1234-123456789013"');
   raise exception 'stale device write';
 exception when sqlstate 'PT409' then null; end;
 if (select selection_data#>'{mushaf_marks_v1,marks,0}' from scoped_fixture) is distinct from mark then
   raise exception 'conflict altered the mark';
 end if;
 foreach bad in array array['{"dk_index":-1}'::jsonb,'{"dk_index":0.5}','{"dk_code":null}','{"dk_version":false}','{"whole_prompt":"true"}','{"kind":"AyahStart"}'] loop
   begin
     insert into scoped_fixture values('new_hifz','pages',jsonb_set(selection,'{mushaf_marks_v1,marks}',jsonb_build_array(mark||bad)),2,2,1,'{}',0,1);
     raise exception 'invalid focus accepted';
   exception when invalid_parameter_value then null; end;
 end loop;
end $$;
-- Historical rows predate today's triggers. A teacher note must leave every scoring field intact.
create temp table score_fixture(activity_type text, selection_data jsonb, teacher_note text,mistakes int,prompts int,pages_count numeric,scoring_version text,penalty_units numeric,penalty_per_page numeric,evaluation text,safety_percentage numeric,points numeric);
insert into score_fixture values('new_hifz','{}','',1,1,1,'v4',9,8,'repeat',65,2),('new_hifz','{}','',0,1,1,'v7',0.25,0.25,'excellent',95,0.94);
create temp table baseline as select to_jsonb(t)-'teacher_note' record from score_fixture t;
CREATE TRIGGER recitation_mushaf_scoring_trigger BEFORE UPDATE OF selection_data ON score_fixture FOR EACH ROW WHEN ((((new.activity_type)::text <> 'tilawah'::text) AND ((old.selection_data ? 'mushaf_marks_v1'::text) OR (new.selection_data ? 'mushaf_marks_v1'::text)) AND (((old.selection_data -> 'over_limit_pages'::text) IS DISTINCT FROM (new.selection_data -> 'over_limit_pages'::text)) OR ((old.selection_data -> 'qcf_line_keys'::text) IS DISTINCT FROM (new.selection_data -> 'qcf_line_keys'::text))))) EXECUTE FUNCTION compute_recitation_scoring();
CREATE TRIGGER recitation_scoring_trigger BEFORE INSERT OR UPDATE OF pages_count, mistakes, prompts ON score_fixture FOR EACH ROW EXECUTE FUNCTION compute_recitation_scoring();
update score_fixture set teacher_note='changed';
do $$begin
 if exists(select record from baseline except select to_jsonb(t)-'teacher_note' from score_fixture t) then raise exception 'rescored'; end if;
end$$;
insert into score_fixture values('new_hifz','{}','new',0,1,1),('new_hifz','{}','new',1,1,1);
do $$begin
 if (select count(*) from score_fixture where teacher_note='new' and scoring_version='v7'
     and safety_percentage=95-20*mistakes)<>2 then raise exception 'unexpected V7 penalty'; end if;
end$$;
rollback;
