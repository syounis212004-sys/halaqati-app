begin;
do $$
declare overview jsonb;
begin
 assert current_setting('test.uid')=auth.uid()::text;
 insert into recitation_entries(id,student_id,session_id,activity_type,pages_count,evaluation,
 start_surah,start_ayah,end_surah,end_ayah,selection_data,mistakes,prompts,safety_percentage,input_method,plan_id)
 values(1,auth.uid(),1,'new_hifz',603,'excellent',1,1,114,5,'{}',0,1,98,'ayahs',auth.uid()),
       (2,auth.uid(),1,'new_hifz',1,'repeat',114,6,114,6,'{}',2,0,60,'ayahs',auth.uid());
 assert (select track_code='general_hifz' from students where id=auth.uid());
 overview:=public.rc_guardian_activity_overview_v14(auth.uid(),auth.uid());
 assert overview#>>'{last_session,attendance}'='excused';
 assert overview#>>'{last_actual,date}'=(current_date-3)::text;
 begin
   perform public.rc_guardian_activity_overview_v14(gen_random_uuid(),auth.uid());
   raise exception 'scope leak';
 exception when insufficient_privilege then null; end;
 update recitation_entries set selection_data='{"quran_segments":["1:1-1:7:ascending","114:1-114:5:ascending"]}' where id=1;
 update recitation_entries set evaluation='good',safety_percentage=78 where id=2;
 assert (select track_code='general_hifz' from students where id=auth.uid()), 'segments contain gaps';
 update recitation_entries set selection_data='{"quran_segments":["1:1-114:5:ascending"]}' where id=1;
 assert (select track_code='tathbit' from students where id=auth.uid()), 'full coverage must transition';
 update recitation_entries set evaluation='good' where id=2;
 assert (select count(*)=1 from smart_plans where status='archived');
 assert (select count(*)=1 from smart_plans where status='completed');
 assert (select count(*)=2 from recitation_entries);
 assert not exists(select from smart_plans where status='active');
 begin
   update smart_plans set status='active' where id=auth.uid();
   raise exception 'replay resurrected plan';
 exception when check_violation then null; end;
end $$;
rollback;
