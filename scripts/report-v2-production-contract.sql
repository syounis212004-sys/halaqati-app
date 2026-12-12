-- Read-only interface preflight; not proof of complete schema parity or RLS correctness.
with expected_column(table_name,column_name,type_name) as (values
('sessions','id','uuid'),
('sessions','halaqa_id','uuid'),
('sessions','session_date','date'),
('sessions','session_type','session_type'),
('sessions','status','text'),
('attendance_records','id','uuid'),
('attendance_records','session_id','uuid'),
('attendance_records','student_id','uuid'),
('attendance_records','status','attendance_status'),
('recitation_entries','id','uuid'),
('recitation_entries','session_id','uuid'),
('recitation_entries','student_id','uuid'),
('recitation_entries','activity_type','activity_type'),
('recitation_entries','start_surah','int2'),
('recitation_entries','start_ayah','int4'),
('recitation_entries','end_surah','int2'),
('recitation_entries','end_ayah','int4'),
('recitation_entries','start_page','numeric'),
('recitation_entries','end_page','numeric'),
('recitation_entries','pages_count','numeric'),
('recitation_entries','mistakes','int4'),
('recitation_entries','prompts','int4'),
('recitation_entries','safety_percentage','numeric'),
('recitation_entries','evaluation','text'),
('recitation_entries','scoring_version','text'),
('recitation_entries','points','numeric'),
('recitation_entries','selection_data','jsonb'),
('recitation_entries','phase_id','uuid'),
('recitation_entries','plan_id','uuid'),
('student_daily_notes','id','uuid'),
('student_daily_notes','session_id','uuid'),
('student_daily_notes','student_id','uuid'),
('student_daily_notes','behavior','behavior_level'),
('student_daily_notes','behavior_score','int2'),
('students','id','uuid'),
('students','halaqa_id','uuid'),
('students','full_name','text'),
('students','track_code','text'),
('students','status','text'),
('halaqas','id','uuid'),
('halaqas','active','bool'),
('halaqas','association_id','uuid'),
('halaqas','halaqa_type','text'),
('profiles','id','uuid'),
('profiles','role','app_role'),
('profiles','active','bool'),
('profiles','frozen','bool'),
('profiles','approval_status','text'),
('student_guardians','student_id','uuid'),
('student_guardians','guardian_id','uuid'),
('student_halaqa_memberships','id','uuid'),
('student_halaqa_memberships','student_id','uuid'),
('student_halaqa_memberships','halaqa_id','uuid'),
('student_halaqa_memberships','joined_at','date'),
('student_halaqa_memberships','ended_at','date'),
('student_halaqa_memberships','status','text'),
('student_halaqa_memberships','membership_type','text'),
('smart_plans','id','uuid'),
('smart_plans','student_id','uuid'),
('smart_plans','halaqa_id','uuid'),
('smart_plans','title','text'),
('smart_plans','scope_type','text'),
('smart_plans','start_date','date'),
('smart_plans','end_date','date'),
('smart_plans','plan_type','text'),
('smart_plans','target_pages','numeric'),
('smart_plans','status','text'),
('smart_plan_phases','id','uuid'),
('smart_plan_phases','plan_id','uuid'),
('smart_plan_phases','phase_type','text'),
('smart_plan_phases','start_date','date'),
('smart_plan_phases','end_date','date'),
('smart_plan_phase_states','phase_id','uuid'),
('smart_plan_phase_states','student_id','uuid'),
('smart_plan_phase_states','status','text'),
('smart_plan_phase_states','start_date_override','date'),
('smart_plan_phase_states','end_date_override','date'),
('smart_plan_phase_states','completed_at','timestamptz'),
('smart_plan_phase_states','frozen_completed_pages','numeric'),
('smart_plan_phase_states','frozen_target_pages','numeric'),
('student_goals','id','uuid'),
('student_goals','student_id','uuid'),
('student_goals','period_start','date'),
('student_goals','period_end','date'),
('student_goals','target_hifz_pages','numeric'),
('student_goals','target_sard_pages','numeric'),
('student_goals','target_review_pages','numeric'),
('smart_plan_month_archives','id','uuid'),
('smart_plan_month_archives','student_id','uuid'),
('smart_plan_month_archives','halaqa_id','uuid'),
('smart_plan_month_archives','period_month','date'),
('smart_plan_month_archives','plan_type','text'),
('smart_plan_month_archives','target_pages','numeric'),
('smart_plan_month_archives','done_pages','numeric'),
('smart_plan_month_archives','sard_target_pages','numeric'),
('smart_plan_month_archives','sard_done_pages','numeric')
), expected_enum(type_name,labels) as (values
('activity_type',array['new_hifz','review_near','review_far','sard','tilawah','test','tathbit']),
('app_role',array['admin','supervisor','teacher','guardian','student','observer']),
('attendance_status',array['present','absent','excused','late']),
('behavior_level',array['excellent','good','normal','needs_attention','warning']),
('session_type',array['tasmee','sard','review','test','tajweed','lesson','other','tilawah'])
), expected_rpc(signature,definer) as (values
('public.assoc_ok(uuid)',true),('public.can_manage_halaqa(uuid)',true),
('public."current_role"()',true),('public.rc18_can_manage_student(uuid)',true),
('public.rc21_can_view_membership(uuid,uuid)',true),('public.rc_awards_v2_snapshot(date,uuid,text)',false),
('public.contest_v2_list()',true),('public.contest_v2_results(uuid,uuid,integer)',true)
), observed as (
 select c.relname::text table_name,a.attname::text column_name,t.typname::text type_name,
 c.relrowsecurity rls,has_table_privilege('authenticated',c.oid,'SELECT') auth_select
 from pg_class c join pg_namespace n on n.oid=c.relnamespace join pg_attribute a on a.attrelid=c.oid and a.attnum>0 and not a.attisdropped
 join pg_type t on t.oid=a.atttypid where n.nspname='public'
), enum_actual as (
 select t.typname::text type_name,array_agg(e.enumlabel::text order by e.enumsortorder) labels
 from pg_type t join pg_enum e on t.oid=e.enumtypid join pg_namespace n on n.oid=t.typnamespace where n.nspname='public' group by t.typname
), issues as (
 select 'column' kind,e.table_name||'.'||e.column_name item,e.type_name expected,o.type_name actual from expected_column e left join observed o using(table_name,column_name) where e.type_name is distinct from o.type_name
 union all
 select distinct 'rls',e.table_name,'RLS and authenticated SELECT',coalesce(o.rls::text||'/'||o.auth_select::text,'missing') from expected_column e left join observed o using(table_name,column_name) where o.rls is distinct from true or o.auth_select is distinct from true
 union all
 select 'enum',e.type_name,e.labels::text,a.labels::text from expected_enum e left join enum_actual a using(type_name) where e.labels is distinct from a.labels
 union all
 select 'rpc',e.signature,'stable; expected definer='||e.definer||'; authenticated execute',coalesce(p.provolatile::text||'; definer='||p.prosecdef||'; execute='||has_function_privilege('authenticated',p.oid,'EXECUTE'),'missing')
 from expected_rpc e left join pg_proc p on p.oid=to_regprocedure(e.signature)
 where p.oid is null or p.provolatile<>'s' or p.prosecdef is distinct from e.definer or not has_function_privilege('authenticated',p.oid,'EXECUTE')
)
select current_setting('server_version_num')::int/10000 pg_major,(select count(*) from expected_column) columns_checked,
(select count(*) from expected_enum) enums_checked,(select count(*) from expected_rpc) rpcs_checked,
count(*) issue_count,coalesce(jsonb_agg(to_jsonb(issues) order by kind,item),'[]'::jsonb) issues from issues;