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
 update scoped_fixture set teacher_note='fixture';
 foreach bad in array array['{"dk_index":-1}'::jsonb,'{"dk_index":0.5}','{"dk_code":null}','{"dk_version":false}','{"whole_prompt":"true"}','{"kind":"AyahStart"}'] loop
   begin
     insert into scoped_fixture values('new_hifz','pages',jsonb_set(selection,'{mushaf_marks_v1,marks}',jsonb_build_array(mark||bad)),2,2,1,'{}',0,1);
     raise exception 'invalid focus accepted';
   exception when invalid_parameter_value then null; end;
 end loop;
end $$;
rollback;
