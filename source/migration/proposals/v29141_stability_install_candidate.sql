-- Halaqati 2.91.41 R3: consolidated forward-only CANDIDATE.
-- NOT approved for production; apply only to an isolated matching staging catalog.
-- First verify live-equivalent PostgREST, prior clients and rollback/recovery.
-- No rollout activation is performed by this script.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='180s';
SET LOCAL search_path=public,pg_catalog;
-- Prevent concurrent mutations/DDL on the affected relations during preflight and installation.
LOCK TABLE public.recitation_entries,public.sessions,public.smart_plan_events,public.smart_plan_phase_states,public.smart_plan_phases,public.smart_plans,public.students IN SHARE ROW EXCLUSIVE MODE;
DO $stability_r3_preflight$ BEGIN
 IF (select jsonb_agg(jsonb_build_object('name',p.proname,'args',pg_get_function_identity_arguments(p.oid),'md5',md5(pg_get_functiondef(p.oid)),'config',to_jsonb(p.proconfig),'anon_execute',has_function_privilege('anon',p.oid,'EXECUTE'),'authenticated_execute',has_function_privilege('authenticated',p.oid,'EXECUTE'),'security_definer',p.prosecdef) order by p.proname,pg_get_function_identity_arguments(p.oid)) from pg_proc p where p.pronamespace='public'::regnamespace and p.proname in ('aa_mushaf_marks_guard_v1','rc151_archive_foreign_phases','rc151_student_track_changed','rc152_roll_tathbit_months_core','rc15_create_smart_plan_bundle','rc15_guard_recitation_track','rc182_start_month','rc191_isolate_cross_month_phases','rc19_start_month','rc19_start_month_pre_rc191','rc_mobile_delta_v2','rc_mobile_delta_v3')) IS DISTINCT FROM '[{"md5":"3569c24b78a0c702dbd904cb29e4780a","args":"","name":"aa_mushaf_marks_guard_v1","config":["search_path=\"\""],"anon_execute":false,"security_definer":false,"authenticated_execute":false},{"md5":"a0ca2c02e5f7d610a16e0591eda314aa","args":"","name":"rc151_archive_foreign_phases","config":["search_path=public"],"anon_execute":false,"security_definer":false,"authenticated_execute":false},{"md5":"ffd623e6f12f57c5cf52a6ab4d68bc83","args":"","name":"rc151_student_track_changed","config":["search_path=public"],"anon_execute":false,"security_definer":false,"authenticated_execute":false},{"md5":"fa889acb517165ffce03292db392613e","args":"","name":"rc152_roll_tathbit_months_core","config":["search_path=public"],"anon_execute":false,"security_definer":true,"authenticated_execute":false},{"md5":"c2d5881f2c438fb0d4468f56791157cd","args":"p_plan jsonb, p_phases jsonb, p_states jsonb","name":"rc15_create_smart_plan_bundle","config":["search_path=public"],"anon_execute":false,"security_definer":false,"authenticated_execute":true},{"md5":"b56229fc6daf1ff8d0dd0acd17db27d8","args":"","name":"rc15_guard_recitation_track","config":["search_path=public"],"anon_execute":false,"security_definer":false,"authenticated_execute":false},{"md5":"b245fee279967aa6f4b64bd0e4139e7a","args":"p_month_start date","name":"rc182_start_month","config":["search_path=public"],"anon_execute":false,"security_definer":true,"authenticated_execute":true},{"md5":"3aa084643d8c0f7e829a129dd82ae5f3","args":"p_month_start date","name":"rc191_isolate_cross_month_phases","config":["search_path=public"],"anon_execute":false,"security_definer":true,"authenticated_execute":true},{"md5":"0a6ba29b1276849c4fb5961dd49bd711","args":"p_month_start date","name":"rc19_start_month","config":["search_path=public"],"anon_execute":false,"security_definer":true,"authenticated_execute":true},{"md5":"dc798871a782cf919c7115eed3fee700","args":"p_month_start date","name":"rc19_start_month_pre_rc191","config":["search_path=public"],"anon_execute":false,"security_definer":true,"authenticated_execute":true},{"md5":"47ab8a5f225e0822b7ecc1827e4c004a","args":"p_dataset text, p_cursor text, p_from date, p_to date","name":"rc_mobile_delta_v2","config":["search_path=\"\""],"anon_execute":false,"security_definer":false,"authenticated_execute":true},{"md5":"5c27af2f1e393f0c27a0fa89bd1cd904","args":"p_dataset text, p_cursor text, p_from date, p_to date","name":"rc_mobile_delta_v3","config":["search_path=pg_catalog, public"],"anon_execute":false,"security_definer":false,"authenticated_execute":true}]'::jsonb THEN
  RAISE EXCEPTION 'STABILITY_R3_DRIFT: functions' USING ERRCODE='55000';
 END IF;
 IF (with tabs as (select oid,relname,relrowsecurity,relforcerowsecurity from pg_class where relnamespace='public'::regnamespace and relname in ('recitation_entries','sessions','smart_plan_events','smart_plan_phase_states','smart_plan_phases','smart_plans','students')) select jsonb_agg(jsonb_build_object('table',relname,'rls',relrowsecurity,'force',relforcerowsecurity,'policy_count',(select count(*) from pg_policy where polrelid=t.oid)) order by relname) from tabs t) IS DISTINCT FROM '[{"rls":true,"force":false,"table":"recitation_entries","policy_count":14},{"rls":true,"force":false,"table":"sessions","policy_count":13},{"rls":true,"force":false,"table":"smart_plan_events","policy_count":8},{"rls":true,"force":false,"table":"smart_plan_phase_states","policy_count":8},{"rls":true,"force":false,"table":"smart_plan_phases","policy_count":7},{"rls":true,"force":false,"table":"smart_plans","policy_count":9},{"rls":true,"force":false,"table":"students","policy_count":15}]'::jsonb THEN
  RAISE EXCEPTION 'STABILITY_R3_DRIFT: RLS' USING ERRCODE='55000';
 END IF;
 IF (with tabs as (select oid,relname,relrowsecurity,relforcerowsecurity from pg_class where relnamespace='public'::regnamespace and relname in ('recitation_entries','sessions','smart_plan_events','smart_plan_phase_states','smart_plan_phases','smart_plans','students')) select jsonb_agg(jsonb_build_object('table',t.relname,'policy',p.polname,'roles',(select jsonb_agg(case when rr=0 then 'public' else (select rolname from pg_roles where oid=rr) end order by rr) from unnest(p.polroles) rr),'command',p.polcmd,'permissive',p.polpermissive,'using_md5',md5(coalesce(pg_get_expr(p.polqual,p.polrelid),'')),'check_md5',md5(coalesce(pg_get_expr(p.polwithcheck,p.polrelid),''))) order by t.relname,p.polname) from pg_policy p join tabs t on t.oid=p.polrelid) IS DISTINCT FROM '[{"roles":["authenticated"],"table":"recitation_entries","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"phase4_record_delete_scope","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"59d8919d7d629c90157433ffd4872962","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"phase4_record_insert_scope","command":"a","check_md5":"59d8919d7d629c90157433ffd4872962","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"phase4_record_read_scope","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"584452c79d5162218fa76e4acd6ee457","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"phase4_record_update_scope","command":"w","check_md5":"59d8919d7d629c90157433ffd4872962","using_md5":"59d8919d7d629c90157433ffd4872962","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"rc18_guardian_recitations_privacy","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"c9c56ddbecdbdd07378237738d8ffc21","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"rc66_assoc_isolation","command":"*","check_md5":"f2cc6161dd1eb245bb5e983ea858505f","using_md5":"f2cc6161dd1eb245bb5e983ea858505f","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"f3a113bf122f101c956207eb337e6385","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"rc66_assoc_write_ins","command":"a","check_md5":"f3a113bf122f101c956207eb337e6385","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"rc66_assoc_write_upd","command":"w","check_md5":"f3a113bf122f101c956207eb337e6385","using_md5":"f3a113bf122f101c956207eb337e6385","permissive":false},{"roles":["authenticated"],"table":"recitation_entries","policy":"recitation_delete","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"309f5abb65801caae7f5e63edd638007","permissive":true},{"roles":["authenticated"],"table":"recitation_entries","policy":"recitation_insert","command":"a","check_md5":"104c74f46c2e2081888a906a85f3965b","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":true},{"roles":["authenticated"],"table":"recitation_entries","policy":"recitation_select","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"3127464849060c8d0293bdcb21c83c17","permissive":true},{"roles":["authenticated"],"table":"recitation_entries","policy":"recitation_update","command":"w","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"309f5abb65801caae7f5e63edd638007","permissive":true},{"roles":["authenticated"],"table":"sessions","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"phase4_sessions_delete_scope","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"0bd40e0a7a5574f4234f01664ce94a12","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"phase4_sessions_insert_scope","command":"a","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"phase4_sessions_read_scope","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"b5e50b00ae87a8ec585e0307b08aa8c2","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"phase4_sessions_write_scope","command":"w","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"0bd40e0a7a5574f4234f01664ce94a12","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"rc66_assoc_isolation","command":"*","check_md5":"816cf80e4ebff20595dcb38dd13390e3","using_md5":"816cf80e4ebff20595dcb38dd13390e3","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"be91622507f5d5958aaf8edb89d77cdc","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"rc66_assoc_write_ins","command":"a","check_md5":"be91622507f5d5958aaf8edb89d77cdc","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"rc66_assoc_write_upd","command":"w","check_md5":"be91622507f5d5958aaf8edb89d77cdc","using_md5":"be91622507f5d5958aaf8edb89d77cdc","permissive":false},{"roles":["authenticated"],"table":"sessions","policy":"sessions_delete","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"8e6a38e54f53be2655f3801e95d52ec1","permissive":true},{"roles":["authenticated"],"table":"sessions","policy":"sessions_insert","command":"a","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":true},{"roles":["authenticated"],"table":"sessions","policy":"sessions_select","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"7e3c780e9003f9201e89c58ce57ac64b","permissive":true},{"roles":["authenticated"],"table":"sessions","policy":"sessions_update","command":"w","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"0bd40e0a7a5574f4234f01664ce94a12","permissive":true},{"roles":["authenticated"],"table":"smart_plan_events","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"smart_plan_events","policy":"rc18_guardian_plan_events_privacy","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"c9c56ddbecdbdd07378237738d8ffc21","permissive":false},{"roles":["authenticated"],"table":"smart_plan_events","policy":"rc66_assoc_isolation","command":"*","check_md5":"ac8e54905d01dd69c381b83051d8b1dd","using_md5":"ac8e54905d01dd69c381b83051d8b1dd","permissive":false},{"roles":["authenticated"],"table":"smart_plan_events","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"7bb6f20205c69e973b1ee683aea0f27d","permissive":false},{"roles":["authenticated"],"table":"smart_plan_events","policy":"rc66_assoc_write_ins","command":"a","check_md5":"7bb6f20205c69e973b1ee683aea0f27d","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"smart_plan_events","policy":"rc66_assoc_write_upd","command":"w","check_md5":"7bb6f20205c69e973b1ee683aea0f27d","using_md5":"7bb6f20205c69e973b1ee683aea0f27d","permissive":false},{"roles":["authenticated"],"table":"smart_plan_events","policy":"smart_plan_events_insert_manage","command":"a","check_md5":"b79a55cb1ea28e77f3859a820214d422","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":true},{"roles":["authenticated"],"table":"smart_plan_events","policy":"smart_plan_events_select_access","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"7d427ac31e07cf1afb8f1c3810f869ed","permissive":true},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"rc18_guardian_phase_states_privacy","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"c9c56ddbecdbdd07378237738d8ffc21","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"rc66_assoc_isolation","command":"*","check_md5":"e4f9955f2356c68bb17605ed132dacae","using_md5":"e4f9955f2356c68bb17605ed132dacae","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"a982f46274140d3e2f7b26a59f57c038","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"rc66_assoc_write_ins","command":"a","check_md5":"a982f46274140d3e2f7b26a59f57c038","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"rc66_assoc_write_upd","command":"w","check_md5":"a982f46274140d3e2f7b26a59f57c038","using_md5":"a982f46274140d3e2f7b26a59f57c038","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"smart_plan_phase_states_manage_access","command":"*","check_md5":"831e798c6e3034bf1f983d2772cb0cc7","using_md5":"831e798c6e3034bf1f983d2772cb0cc7","permissive":true},{"roles":["authenticated"],"table":"smart_plan_phase_states","policy":"smart_plan_phase_states_select_access","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"d08e25e3f82f84d33fc9478c39cf819d","permissive":true},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"rc66_assoc_isolation","command":"*","check_md5":"0b16e66af98d8913ce81350604444e0f","using_md5":"0b16e66af98d8913ce81350604444e0f","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"41562a15adcb3c4343dc2fe14963f1c8","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"rc66_assoc_write_ins","command":"a","check_md5":"41562a15adcb3c4343dc2fe14963f1c8","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"rc66_assoc_write_upd","command":"w","check_md5":"41562a15adcb3c4343dc2fe14963f1c8","using_md5":"41562a15adcb3c4343dc2fe14963f1c8","permissive":false},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"smart_plan_phases_manage_access","command":"*","check_md5":"e91b13611229cda960f1ef622febb4bf","using_md5":"e91b13611229cda960f1ef622febb4bf","permissive":true},{"roles":["authenticated"],"table":"smart_plan_phases","policy":"smart_plan_phases_select_access","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"134bcb663f67c95d5838e35f09636d74","permissive":true},{"roles":["authenticated"],"table":"smart_plans","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"smart_plans","policy":"rc66_assoc_isolation","command":"*","check_md5":"6b02d71d538c8428ac3d4269be5c143c","using_md5":"6b02d71d538c8428ac3d4269be5c143c","permissive":false},{"roles":["authenticated"],"table":"smart_plans","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"f336162a2e72471275a970cc9310f025","permissive":false},{"roles":["authenticated"],"table":"smart_plans","policy":"rc66_assoc_write_ins","command":"a","check_md5":"f336162a2e72471275a970cc9310f025","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"smart_plans","policy":"rc66_assoc_write_upd","command":"w","check_md5":"f336162a2e72471275a970cc9310f025","using_md5":"f336162a2e72471275a970cc9310f025","permissive":false},{"roles":["authenticated"],"table":"smart_plans","policy":"smart_plans_delete_manage","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"d20275e2c4e7da1feae1f917ea14a011","permissive":true},{"roles":["authenticated"],"table":"smart_plans","policy":"smart_plans_insert_manage","command":"a","check_md5":"fe5d600ec5b6f5875fe0a912b06a67be","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":true},{"roles":["authenticated"],"table":"smart_plans","policy":"smart_plans_select_access","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"6e41f382b93420d08007698d530a216a","permissive":true},{"roles":["authenticated"],"table":"smart_plans","policy":"smart_plans_update_manage","command":"w","check_md5":"d20275e2c4e7da1feae1f917ea14a011","using_md5":"d20275e2c4e7da1feae1f917ea14a011","permissive":true},{"roles":["authenticated"],"table":"students","policy":"a12_operational_actor","command":"*","check_md5":"d86c41ee489c7bac8eab98cf2296f738","using_md5":"d86c41ee489c7bac8eab98cf2296f738","permissive":false},{"roles":["authenticated"],"table":"students","policy":"phase4_students_delete_scope","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"0bd40e0a7a5574f4234f01664ce94a12","permissive":false},{"roles":["authenticated"],"table":"students","policy":"phase4_students_insert_scope","command":"a","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"students","policy":"phase4_students_read_scope","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"98282b9f734d2165f8351d77c4795c2a","permissive":false},{"roles":["authenticated"],"table":"students","policy":"phase4_students_update_scope","command":"w","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"0bd40e0a7a5574f4234f01664ce94a12","permissive":false},{"roles":["authenticated"],"table":"students","policy":"rc18_guardian_students_privacy","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"487344be58af8157c731e1fb01f05faf","permissive":false},{"roles":["authenticated"],"table":"students","policy":"rc66_assoc_isolation","command":"*","check_md5":"acb49e21c5337e8a0f2d646258b48b5d","using_md5":"acb49e21c5337e8a0f2d646258b48b5d","permissive":false},{"roles":["authenticated"],"table":"students","policy":"rc66_assoc_write_del","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"59702d109998542978638bdeab64fa76","permissive":false},{"roles":["authenticated"],"table":"students","policy":"rc66_assoc_write_ins","command":"a","check_md5":"59702d109998542978638bdeab64fa76","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":false},{"roles":["authenticated"],"table":"students","policy":"rc66_assoc_write_upd","command":"w","check_md5":"59702d109998542978638bdeab64fa76","using_md5":"59702d109998542978638bdeab64fa76","permissive":false},{"roles":["authenticated"],"table":"students","policy":"students_delete","command":"d","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"eb8da1c8b786b1b2139ec11fd47f7d8f","permissive":true},{"roles":["authenticated"],"table":"students","policy":"students_insert","command":"a","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"d41d8cd98f00b204e9800998ecf8427e","permissive":true},{"roles":["authenticated"],"table":"students","policy":"students_secondary_membership_select","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"049280cb38f8618d7a090f4477e1efaf","permissive":true},{"roles":["authenticated"],"table":"students","policy":"students_select","command":"r","check_md5":"d41d8cd98f00b204e9800998ecf8427e","using_md5":"f68f8d4007f0d5d40332fa878194d857","permissive":true},{"roles":["authenticated"],"table":"students","policy":"students_update","command":"w","check_md5":"0bd40e0a7a5574f4234f01664ce94a12","using_md5":"0bd40e0a7a5574f4234f01664ce94a12","permissive":true}]'::jsonb THEN
  RAISE EXCEPTION 'STABILITY_R3_DRIFT: policies' USING ERRCODE='55000';
 END IF;
 IF (with tabs as (select oid,relname,relrowsecurity,relforcerowsecurity from pg_class where relnamespace='public'::regnamespace and relname in ('recitation_entries','sessions','smart_plan_events','smart_plan_phase_states','smart_plan_phases','smart_plans','students')) select jsonb_agg(jsonb_build_object('table',t.relname,'name',g.tgname,'enabled',g.tgenabled,'definition',pg_get_triggerdef(g.oid)) order by t.relname,g.tgname) from pg_trigger g join tabs t on t.oid=g.tgrelid where not g.tgisinternal) IS DISTINCT FROM '[{"name":"aa_mushaf_marks_guard_v1","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER aa_mushaf_marks_guard_v1 BEFORE INSERT OR UPDATE ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION aa_mushaf_marks_guard_v1()"},{"name":"b1_shadow_recitation_iud","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER b1_shadow_recitation_iud AFTER INSERT OR DELETE OR UPDATE ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_recitation_scope()"},{"name":"rc15_guard_recitation_track","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER rc15_guard_recitation_track BEFORE INSERT OR UPDATE OF student_id, session_id, activity_type, plan_id, phase_id ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION rc15_guard_recitation_track()"},{"name":"rc_log_change_trg","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.recitation_entries FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"recitation_mushaf_scoring_trigger","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER recitation_mushaf_scoring_trigger BEFORE UPDATE OF selection_data ON public.recitation_entries FOR EACH ROW WHEN ((((new.activity_type)::text <> ''tilawah''::text) AND ((old.selection_data ? ''mushaf_marks_v1''::text) OR (new.selection_data ? ''mushaf_marks_v1''::text)) AND (((old.selection_data -> ''over_limit_pages''::text) IS DISTINCT FROM (new.selection_data -> ''over_limit_pages''::text)) OR ((old.selection_data -> ''qcf_line_keys''::text) IS DISTINCT FROM (new.selection_data -> ''qcf_line_keys''::text))))) EXECUTE FUNCTION compute_recitation_scoring()"},{"name":"recitation_scoring_trigger","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER recitation_scoring_trigger BEFORE INSERT OR UPDATE OF pages_count, mistakes, prompts ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION compute_recitation_scoring()"},{"name":"zz_tilawah_score_guard_v2","table":"recitation_entries","enabled":"O","definition":"CREATE TRIGGER zz_tilawah_score_guard_v2 BEFORE INSERT OR UPDATE ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION rc_tilawah_score_guard_v2()"},{"name":"phase4_record_session_reopen","table":"sessions","enabled":"O","definition":"CREATE TRIGGER phase4_record_session_reopen AFTER UPDATE OF status ON public.sessions FOR EACH ROW EXECUTE FUNCTION halaqati_lifecycle_private.record_manual_reopen()"},{"name":"protect_assessed_session_scope_v12","table":"sessions","enabled":"O","definition":"CREATE TRIGGER protect_assessed_session_scope_v12 BEFORE UPDATE OF halaqa_id, session_type ON public.sessions FOR EACH ROW EXECUTE FUNCTION halaqati_education_private.protect_assessed_session_scope()"},{"name":"rc182_audit_sessions","table":"sessions","enabled":"O","definition":"CREATE TRIGGER rc182_audit_sessions AFTER INSERT OR DELETE OR UPDATE ON public.sessions FOR EACH ROW EXECUTE FUNCTION rc18_audit_management_mutation()"},{"name":"rc24_4_snapshot_session_before_delete","table":"sessions","enabled":"O","definition":"CREATE TRIGGER rc24_4_snapshot_session_before_delete BEFORE DELETE ON public.sessions FOR EACH ROW EXECUTE FUNCTION rc24_4_snapshot_session_before_delete()"},{"name":"rc_log_change_trg","table":"sessions","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.sessions FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"sessions","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.sessions FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"trg_halaqati_delete_cancelled_session","table":"sessions","enabled":"O","definition":"CREATE TRIGGER trg_halaqati_delete_cancelled_session AFTER UPDATE OF status ON public.sessions FOR EACH ROW WHEN ((new.status = ''cancelled''::text)) EXECUTE FUNCTION halaqati_delete_cancelled_session()"},{"name":"zz_no_new_review_sessions_v2","table":"sessions","enabled":"O","definition":"CREATE TRIGGER zz_no_new_review_sessions_v2 BEFORE INSERT OR UPDATE OF session_type ON public.sessions FOR EACH ROW EXECUTE FUNCTION rc_no_new_review_sessions_v2()"},{"name":"rc_guard_zero_phase_completion_event","table":"smart_plan_events","enabled":"O","definition":"CREATE TRIGGER rc_guard_zero_phase_completion_event BEFORE INSERT OR UPDATE ON public.smart_plan_events FOR EACH ROW EXECUTE FUNCTION rc_guard_zero_phase_completion_event()"},{"name":"rc_log_change_trg","table":"smart_plan_events","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plan_events FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"smart_plan_events","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plan_events FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"rc_log_change_trg","table":"smart_plan_phase_states","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plan_phase_states FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"smart_plan_phase_states","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plan_phase_states FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"trg_rc112_validate_phase_student_scope","table":"smart_plan_phase_states","enabled":"O","definition":"CREATE TRIGGER trg_rc112_validate_phase_student_scope BEFORE INSERT OR UPDATE ON public.smart_plan_phase_states FOR EACH ROW EXECUTE FUNCTION rc112_validate_phase_student_scope()"},{"name":"zz_rc_phase_frozen_zero_guard","table":"smart_plan_phase_states","enabled":"O","definition":"CREATE TRIGGER zz_rc_phase_frozen_zero_guard BEFORE INSERT OR UPDATE ON public.smart_plan_phase_states FOR EACH ROW EXECUTE FUNCTION rc_phase_frozen_zero_guard()"},{"name":"rc15_guard_phase_type","table":"smart_plan_phases","enabled":"O","definition":"CREATE TRIGGER rc15_guard_phase_type BEFORE INSERT OR UPDATE OF phase_type, plan_id, status ON public.smart_plan_phases FOR EACH ROW EXECUTE FUNCTION rc15_guard_phase_type()"},{"name":"rc_log_change_trg","table":"smart_plan_phases","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plan_phases FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"smart_plan_phases","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plan_phases FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"trg_rc112_bump_phase_revision","table":"smart_plan_phases","enabled":"O","definition":"CREATE TRIGGER trg_rc112_bump_phase_revision BEFORE UPDATE ON public.smart_plan_phases FOR EACH ROW EXECUTE FUNCTION rc112_bump_phase_revision()"},{"name":"trg_rc112_validate_phase_mutation","table":"smart_plan_phases","enabled":"O","definition":"CREATE TRIGGER trg_rc112_validate_phase_mutation BEFORE INSERT OR UPDATE ON public.smart_plan_phases FOR EACH ROW EXECUTE FUNCTION rc112_validate_phase_mutation()"},{"name":"rc151_archive_foreign_phases","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc151_archive_foreign_phases AFTER INSERT OR UPDATE OF plan_type ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc151_archive_foreign_phases()"},{"name":"rc15_normalize_smart_plan","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc15_normalize_smart_plan BEFORE INSERT OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc15_normalize_smart_plan()"},{"name":"rc18_audit_smart_plans","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc18_audit_smart_plans AFTER INSERT OR DELETE OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc18_audit_management_mutation()"},{"name":"rc202_snapshot_plan_before_month_rollover","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc202_snapshot_plan_before_month_rollover BEFORE UPDATE OF start_date, end_date, period_month ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc202_snapshot_plan_before_month_rollover()"},{"name":"rc23_guard_smart_plan_consistency","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc23_guard_smart_plan_consistency BEFORE INSERT OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc23_guard_smart_plan_consistency()"},{"name":"rc_log_change_trg","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plans FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"smart_plans_set_updated_at","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER smart_plans_set_updated_at BEFORE UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION smart_plan_set_updated_at()"},{"name":"trg_halaqati_normalize_smart_plan_scope_target","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER trg_halaqati_normalize_smart_plan_scope_target BEFORE INSERT OR UPDATE OF scope_type, student_id, category_id ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION halaqati_normalize_smart_plan_scope_target()"},{"name":"zz_halaqati_guard_plan_program_scope","table":"smart_plans","enabled":"O","definition":"CREATE TRIGGER zz_halaqati_guard_plan_program_scope BEFORE INSERT OR UPDATE OF halaqa_id ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION halaqati_repair_private.guard_plan_program_scope()"},{"name":"link_student_guardian_and_teacher_trigger","table":"students","enabled":"O","definition":"CREATE TRIGGER link_student_guardian_and_teacher_trigger AFTER INSERT OR UPDATE OF guardian_email, primary_teacher_id, halaqa_id ON public.students FOR EACH ROW EXECUTE FUNCTION link_student_guardian_and_teacher()"},{"name":"prevent_duplicate_active_student_trigger","table":"students","enabled":"O","definition":"CREATE TRIGGER prevent_duplicate_active_student_trigger BEFORE INSERT OR UPDATE OF full_name, halaqa_id, national_id, status ON public.students FOR EACH ROW EXECUTE FUNCTION prevent_duplicate_active_student()"},{"name":"rc151_student_track_changed","table":"students","enabled":"O","definition":"CREATE TRIGGER rc151_student_track_changed AFTER UPDATE OF track_code ON public.students FOR EACH ROW EXECUTE FUNCTION rc151_student_track_changed()"},{"name":"rc22_normalize_student_enrollment_date","table":"students","enabled":"O","definition":"CREATE TRIGGER rc22_normalize_student_enrollment_date BEFORE INSERT OR UPDATE OF enrollment_date ON public.students FOR EACH ROW EXECUTE FUNCTION rc22_normalize_student_enrollment_date()"},{"name":"rc23_pause_plans_for_nonactive_student","table":"students","enabled":"O","definition":"CREATE TRIGGER rc23_pause_plans_for_nonactive_student AFTER UPDATE OF status ON public.students FOR EACH ROW EXECUTE FUNCTION rc23_pause_plans_for_nonactive_student()"},{"name":"rc66_stamp_association","table":"students","enabled":"O","definition":"CREATE TRIGGER rc66_stamp_association BEFORE INSERT ON public.students FOR EACH ROW EXECUTE FUNCTION stamp_association()"},{"name":"rc90_student_assoc","table":"students","enabled":"O","definition":"CREATE TRIGGER rc90_student_assoc BEFORE INSERT OR UPDATE OF halaqa_id ON public.students FOR EACH ROW EXECUTE FUNCTION rc90_student_assoc()"},{"name":"rc_log_change_trg","table":"students","enabled":"O","definition":"CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.students FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change(''id'')"},{"name":"rc_mobile_truncate_trg","table":"students","enabled":"O","definition":"CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.students FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change()"},{"name":"students_set_updated_at","table":"students","enabled":"O","definition":"CREATE TRIGGER students_set_updated_at BEFORE UPDATE ON public.students FOR EACH ROW EXECUTE FUNCTION halaqati_set_updated_at()"}]'::jsonb THEN
  RAISE EXCEPTION 'STABILITY_R3_DRIFT: triggers' USING ERRCODE='55000';
 END IF;
 IF (with tabs as (select oid,relname,relrowsecurity,relforcerowsecurity from pg_class where relnamespace='public'::regnamespace and relname in ('recitation_entries','sessions','smart_plan_events','smart_plan_phase_states','smart_plan_phases','smart_plans','students')) select jsonb_agg(jsonb_build_object('table',t.relname,'role',r,'select',has_table_privilege(r,t.oid,'select'),'insert',has_table_privilege(r,t.oid,'insert'),'update',has_table_privilege(r,t.oid,'update'),'delete',has_table_privilege(r,t.oid,'delete')) order by t.relname,r) from tabs t cross join unnest(array['anon','authenticated']) r) IS DISTINCT FROM '[{"role":"anon","table":"recitation_entries","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"recitation_entries","delete":true,"insert":true,"select":true,"update":true},{"role":"anon","table":"sessions","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"sessions","delete":true,"insert":true,"select":true,"update":true},{"role":"anon","table":"smart_plan_events","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"smart_plan_events","delete":false,"insert":true,"select":true,"update":false},{"role":"anon","table":"smart_plan_phase_states","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"smart_plan_phase_states","delete":true,"insert":true,"select":true,"update":true},{"role":"anon","table":"smart_plan_phases","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"smart_plan_phases","delete":true,"insert":true,"select":true,"update":true},{"role":"anon","table":"smart_plans","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"smart_plans","delete":true,"insert":true,"select":true,"update":true},{"role":"anon","table":"students","delete":false,"insert":false,"select":false,"update":false},{"role":"authenticated","table":"students","delete":true,"insert":true,"select":true,"update":true}]'::jsonb THEN
  RAISE EXCEPTION 'STABILITY_R3_DRIFT: table grants' USING ERRCODE='55000';
 END IF;
END $stability_r3_preflight$;
-- Source: track_history.sql
-- CANDIDATE ONLY; requires staging role/trigger rehearsal and version drift preflight.
-- No direct writes to history by API roles. The history starts at installation,
-- not at enrollment; no invented transitions before the observed baseline.
CREATE SCHEMA IF NOT EXISTS halaqati_stability_private;
REVOKE ALL ON SCHEMA halaqati_stability_private FROM PUBLIC, anon, authenticated;
CREATE TABLE IF NOT EXISTS public.student_track_history (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
 effective_date date NOT NULL,
 track_code text CHECK (track_code IS NULL OR track_code IN ('general_hifz','tathbit')),
 previous_track_code text CHECK (previous_track_code IS NULL OR previous_track_code IN ('general_hifz','tathbit')),
 event_kind text NOT NULL CHECK (event_kind IN ('baseline','change')),
 actor_id uuid,
 recorded_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS student_track_history_lookup ON public.student_track_history(student_id,effective_date DESC,id DESC);
ALTER TABLE public.student_track_history ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.student_track_history FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.student_track_history TO authenticated;
DROP POLICY IF EXISTS stability_track_read ON public.student_track_history;
CREATE POLICY stability_track_read ON public.student_track_history FOR SELECT TO authenticated
 USING (public."current_role"() IS NOT NULL AND public.rc18_can_manage_student(student_id));
-- Lock out concurrent track edits during baseline capture/trigger installation.
LOCK TABLE public.students IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO public.student_track_history(student_id,effective_date,track_code,event_kind)
SELECT s.id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date,s.track_code,'baseline'
FROM public.students s WHERE NOT EXISTS (SELECT 1 FROM public.student_track_history h WHERE h.student_id=s.id);
CREATE OR REPLACE FUNCTION halaqati_stability_private.record_track_history()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $history$
BEGIN
 IF TG_OP = 'INSERT' THEN
   INSERT INTO public.student_track_history(student_id,effective_date,track_code,event_kind,actor_id)
   VALUES (NEW.id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date,NEW.track_code,'baseline',auth.uid());
 ELSIF NEW.track_code IS DISTINCT FROM OLD.track_code THEN
   INSERT INTO public.student_track_history(student_id,effective_date,track_code,previous_track_code,event_kind,actor_id)
   VALUES (NEW.id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date,NEW.track_code,OLD.track_code,'change',auth.uid());
 END IF;
 RETURN NEW;
END $history$;
REVOKE ALL ON FUNCTION halaqati_stability_private.record_track_history() FROM PUBLIC,anon,authenticated;
DROP TRIGGER IF EXISTS stability_student_track_history ON public.students;
CREATE TRIGGER stability_student_track_history AFTER INSERT OR UPDATE OF track_code ON public.students
FOR EACH ROW EXECUTE FUNCTION halaqati_stability_private.record_track_history();
-- Remove the historical type rewrite only. Explicit transition/plan creation is separate.
CREATE OR REPLACE FUNCTION public.rc151_student_track_changed()
RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $track$
BEGIN RETURN NEW; END $track$;
CREATE OR REPLACE FUNCTION public.rc15_guard_recitation_track()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
declare
  v_tathbit boolean;
  v_plan_type text;
  v_date date;
  v_program boolean;
  v_saved public.recitation_entries%rowtype;
  v_track text;
  v_has_track boolean;
begin
  select coalesce(nullif(h.halaqa_type, ''), 'regular') <> 'regular'
    into v_program
    from public.sessions s join public.halaqas h on h.id = s.halaqa_id
    where s.id = new.session_id;

  -- Programs assess recitation independently of the student's memorization track.
  -- Preserve RLS and any membership checks on the existing write path.
  if coalesce(v_program, false) and new.activity_type::text not in ('tilawah', 'test') then
    raise exception 'جلسات البرامج تقبل التلاوة والاختبار فقط' using errcode = '23514';
  end if;
  if coalesce(v_program, false) or new.activity_type::text = 'tilawah' then
    new.plan_id := null;
    new.phase_id := null;
    return new;
  end if;

  -- Preserve an existing entry's recorded classification on metadata edits, including legacy upserts.
  -- No new row receives this exception: identity, student, session and activity must match.
  if TG_OP = 'UPDATE' then
    v_saved := OLD;
  else
    select * into v_saved from public.recitation_entries where id = new.id;
  end if;
  if v_saved.id is not null and v_saved.student_id = new.student_id
     and v_saved.session_id = new.session_id and v_saved.activity_type = new.activity_type
     and (new.plan_id is null or new.plan_id is not distinct from v_saved.plan_id)
     and (new.phase_id is null or new.phase_id is not distinct from v_saved.phase_id) then
    new.plan_id := v_saved.plan_id;
    new.phase_id := v_saved.phase_id;
    return new;
  end if;
  select s.session_date into v_date from public.sessions s where s.id = new.session_id;
  select h.track_code into v_track from public.student_track_history h
   where h.student_id = new.student_id and h.effective_date <= v_date
   order by h.effective_date desc,h.id desc limit 1;
  v_has_track := FOUND;
  if not v_has_track then
    -- Do not invent a historical track for new late entries from before the history baseline
    -- once a real transition has occurred. Existing exact-identity edits are handled above.
    if exists (select 1 from public.student_track_history h where h.student_id = new.student_id and h.event_kind = 'change') then
      raise exception 'مسار الطالب التاريخي غير مؤكد؛ يحتاج السجل إلى مراجعة مخولة' using errcode='23514';
    end if;
    select s.track_code into v_track from public.students s where s.id = new.student_id;
  end if;
  v_tathbit := v_track = 'tathbit';
  if coalesce(v_tathbit, false) then
    if new.activity_type::text not in ('tathbit','test') then
      if new.activity_type::text in ('review','review_near','review_far') then
        new.activity_type := 'tathbit'::public.activity_type;
      else
        raise exception 'طالب مسار التثبيت يُسجَّل له تثبيت فقط' using errcode = '23514';
      end if;
    end if;
    new.phase_id := null;
    if new.plan_id is not null then
      select p.plan_type into v_plan_type from public.smart_plans p where p.id = new.plan_id;
      if v_plan_type is distinct from 'tathbit' then new.plan_id := null; end if;
    end if;
    if new.plan_id is null then
      select s.session_date into v_date from public.sessions s where s.id = new.session_id;
      select p.id into new.plan_id from public.smart_plans p
       where p.student_id = new.student_id and p.plan_type = 'tathbit' and p.status <> 'archived'
         and coalesce(v_date, current_date) between p.start_date and p.end_date
       order by p.start_date desc limit 1;
    end if;
  else
    if new.activity_type::text = 'tathbit' then
      raise exception 'التثبيت نشاط خاص بطلاب مسار التثبيت' using errcode = '23514';
    end if;
    if new.plan_id is not null
       and exists (select 1 from public.smart_plans p where p.id = new.plan_id and p.plan_type = 'tathbit') then
      new.plan_id := null;
    end if;
  end if;
  return new;
end $function$;

-- Source: khatm_approval.sql
-- CANDIDATE ONLY: install track_history.sql first. Explicit approval, not inferred Quran coverage.
CREATE TABLE IF NOT EXISTS halaqati_stability_private.khatm_rollout (
 singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
 enabled boolean NOT NULL DEFAULT false
);
ALTER TABLE halaqati_stability_private.khatm_rollout ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.khatm_rollout FROM PUBLIC,anon,authenticated;
INSERT INTO halaqati_stability_private.khatm_rollout(singleton,enabled) VALUES(true,false) ON CONFLICT(singleton) DO NOTHING;
CREATE OR REPLACE FUNCTION halaqati_stability_private.khatm_enabled()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $cap$
 SELECT auth.uid() IS NOT NULL AND coalesce(public."current_role"()::text IN ('admin','teacher','supervisor'),false)
 AND coalesce((SELECT enabled FROM halaqati_stability_private.khatm_rollout WHERE singleton),false)
$cap$;
REVOKE ALL ON FUNCTION halaqati_stability_private.khatm_enabled() FROM PUBLIC,anon,authenticated;
GRANT USAGE ON SCHEMA halaqati_stability_private TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.khatm_enabled() TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_khatm_capabilities()
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $cap$
 SELECT jsonb_build_object('version',1,'enabled',halaqati_stability_private.khatm_enabled())
$cap$;
REVOKE ALL ON FUNCTION public.rc_stability_khatm_capabilities() FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_khatm_capabilities() TO authenticated;

CREATE TABLE IF NOT EXISTS halaqati_stability_private.khatm_approvals (
 request_id uuid PRIMARY KEY,
 student_id uuid NOT NULL,
 actor_id uuid NOT NULL,
 arguments jsonb NOT NULL,
 plan_id uuid NOT NULL UNIQUE,
 approved_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
ALTER TABLE halaqati_stability_private.khatm_approvals ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.khatm_approvals FROM PUBLIC,anon,authenticated;

CREATE OR REPLACE FUNCTION halaqati_stability_private.approve_khatm(
 p_student_id uuid,p_request_id uuid,p_expected_track text,p_start_surah int,p_start_ayah int,
 p_route text,p_target_pages numeric,p_continuous boolean,p_reason text,p_schedule smallint[]
) RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $approve$
DECLARE
 v_student public.students%rowtype;
 v_actor uuid:=auth.uid();
 v_role text;
 v_day date:=(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date;
 v_end date:=(date_trunc('month',v_day::timestamp)+interval '1 month - 1 day')::date;
 v_counts constant int[]:=ARRAY[7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6];
 v_args jsonb;
 v_previous halaqati_stability_private.khatm_approvals%rowtype;
BEGIN
 IF NOT halaqati_stability_private.khatm_enabled() THEN RAISE EXCEPTION 'اعتماد الختم غير مفعّل أو غير مخول' USING ERRCODE='42501'; END IF;
 v_role:=public."current_role"()::text;
 IF v_actor IS NULL OR v_role IS NULL OR v_role NOT IN ('admin','teacher','supervisor') THEN
  RAISE EXCEPTION 'صلاحية اعتماد الختم غير متاحة' USING ERRCODE='42501';
 END IF;
 IF p_student_id IS NULL OR p_request_id IS NULL OR p_expected_track IS NULL OR p_expected_track NOT IN ('general_hifz','tathbit')
    OR p_start_surah IS NULL OR p_start_surah NOT BETWEEN 1 AND 114
    OR p_start_ayah IS NULL OR p_start_ayah NOT BETWEEN 1 AND v_counts[p_start_surah]
    OR p_route IS NULL OR p_route NOT IN ('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs')
    OR p_target_pages IS NULL OR NOT (p_target_pages>0 AND p_target_pages<=604)
    OR p_continuous IS NULL OR nullif(btrim(p_reason),'') IS NULL OR length(p_reason)>1000
    OR p_schedule IS NULL OR cardinality(p_schedule) NOT BETWEEN 1 AND 7
    OR EXISTS(SELECT 1 FROM unnest(p_schedule) x WHERE x IS NULL OR x NOT BETWEEN 0 AND 6)
    OR cardinality(p_schedule)<>(SELECT count(DISTINCT x) FROM unnest(p_schedule) x) THEN
  RAISE EXCEPTION 'إعدادات اعتماد الختم غير صالحة' USING ERRCODE='22023';
 END IF;
 -- Match the existing rollover locks before the student lock to serialize plan creation.
 PERFORM pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
 SELECT * INTO v_student FROM public.students WHERE id=p_student_id FOR UPDATE;
 IF NOT FOUND OR NOT public.can_manage_halaqa(v_student.halaqa_id)
    OR NOT public.assoc_ok(v_student.association_id) OR NOT public.assoc_writable(v_student.association_id)
    OR v_student.status<>'active'
    OR NOT EXISTS(SELECT 1 FROM public.halaqas h WHERE h.id=v_student.halaqa_id AND coalesce(nullif(h.halaqa_type,''),'regular')='regular') THEN
  RAISE EXCEPTION 'الطالب خارج نطاق الاعتماد أو غير نشط' USING ERRCODE='42501';
 END IF;
 v_args:=jsonb_build_object('student',p_student_id,'expected_track',p_expected_track,'surah',p_start_surah,'ayah',p_start_ayah,'route',p_route,'pages',p_target_pages,'continuous',p_continuous,'reason',btrim(p_reason),'schedule',to_jsonb(p_schedule));
 SELECT * INTO v_previous FROM halaqati_stability_private.khatm_approvals WHERE request_id=p_request_id;
 IF FOUND THEN
  IF v_previous.student_id<>p_student_id OR v_previous.actor_id<>v_actor OR v_previous.arguments IS DISTINCT FROM v_args THEN
    RAISE EXCEPTION 'طلب اعتماد مكرر بمحتوى مختلف' USING ERRCODE='PT409';
  END IF;
  RETURN jsonb_build_object('ok',true,'request_id',p_request_id,'plan_id',v_previous.plan_id);
 END IF;
 IF v_student.track_code IS DISTINCT FROM p_expected_track THEN RAISE EXCEPTION 'تغير مسار الطالب؛ حدّث البيانات' USING ERRCODE='PT409'; END IF;
 IF EXISTS(SELECT 1 FROM halaqati_stability_private.khatm_approvals WHERE student_id=p_student_id) THEN
  RAISE EXCEPTION 'يوجد اعتماد سابق؛ استخدم تصحيح الاعتماد المخول' USING ERRCODE='PT409';
 END IF;
 IF EXISTS(SELECT 1 FROM public.smart_plans p WHERE p.student_id=p_student_id AND p.plan_type='tathbit' AND p.status IN ('active','paused','draft') AND p.end_date>=v_day) THEN
  RAISE EXCEPTION 'توجد خطة تثبيت حالية أو قادمة؛ راجعها قبل الاعتماد' USING ERRCODE='PT409';
 END IF;
 -- Keep historical plan type, dates, achieved work and phase states intact.
 -- Pause only unfinished individual general plans, not completed/frozen history or shared plans.
 UPDATE public.smart_plans SET status='paused'
 WHERE student_id=p_student_id AND scope_type='student' AND plan_type<>'tathbit'
   AND status IN ('active','draft') AND frozen_at IS NULL AND end_date>=v_day;
 UPDATE public.students SET track_code='tathbit' WHERE id=p_student_id;
 INSERT INTO public.smart_plans(id,scope_type,halaqa_id,student_id,plan_type,review_tier,title,
   goal_unit,target_units,target_pages,start_date,end_date,schedule_weekdays,auto_extend,
   range_start_surah,range_start_ayah,status,settings,created_by,period_month)
 VALUES(p_request_id,'student',v_student.halaqa_id,p_student_id,'tathbit','none','خطة تثبيت بعد اعتماد الختم',
   'pages',p_target_pages,p_target_pages,v_day,v_end,p_schedule,false,
   p_start_surah,p_start_ayah,'active',
   jsonb_build_object('route_direction',p_route,'tathbit_cycle_mode',CASE WHEN p_continuous THEN 'continuous' ELSE 'finite' END,'continuation_mode','manual','khatm_request_id',p_request_id),
   v_actor,date_trunc('month',v_day::timestamp)::date);
 INSERT INTO halaqati_stability_private.khatm_approvals(request_id,student_id,actor_id,arguments,plan_id)
 VALUES(p_request_id,p_student_id,v_actor,v_args,p_request_id);
 RETURN jsonb_build_object('ok',true,'request_id',p_request_id,'plan_id',p_request_id);
END $approve$;
REVOKE ALL ON FUNCTION halaqati_stability_private.approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) FROM PUBLIC,anon,authenticated;
GRANT USAGE ON SCHEMA halaqati_stability_private TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_approve_khatm(
 p_student_id uuid,p_request_id uuid,p_expected_track text,p_start_surah int,p_start_ayah int,
 p_route text,p_target_pages numeric,p_continuous boolean,p_reason text,p_schedule smallint[]
) RETURNS jsonb LANGUAGE sql SECURITY INVOKER SET search_path='' AS $wrapper$
 SELECT halaqati_stability_private.approve_khatm(p_student_id,p_request_id,p_expected_track,p_start_surah,p_start_ayah,p_route,p_target_pages,p_continuous,p_reason,p_schedule);
$wrapper$;
REVOKE ALL ON FUNCTION public.rc_stability_approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) TO authenticated;

-- Source: session_duty_observations.sql
-- Candidate only: first observed duty, not a reconstructed or server-computed score.
-- Install only after staging approval. No production activation.
CREATE SCHEMA IF NOT EXISTS halaqati_stability_private;
REVOKE ALL ON SCHEMA halaqati_stability_private FROM PUBLIC,anon;
CREATE TABLE IF NOT EXISTS halaqati_stability_private.session_duty_rollout (
 singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton), enabled boolean NOT NULL DEFAULT false
);
INSERT INTO halaqati_stability_private.session_duty_rollout VALUES(true,false) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS halaqati_stability_private.session_duty_observations (
 session_id uuid NOT NULL, student_id uuid NOT NULL, plan_id uuid NOT NULL,
 activity_key text NOT NULL CHECK(activity_key IN ('hifz','sard','review','tathbit')),
 session_date date NOT NULL, session_halaqa_id uuid NOT NULL, plan_updated_at timestamptz NOT NULL, student_track text,
 actor_id uuid NOT NULL, captured_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 duty jsonb NOT NULL, PRIMARY KEY(session_id,student_id,plan_id,activity_key)
);
-- Older dormant installations have no trustworthy scope provenance; those rows remain excluded.
ALTER TABLE halaqati_stability_private.session_duty_observations ADD COLUMN IF NOT EXISTS session_halaqa_id uuid;
ALTER TABLE halaqati_stability_private.session_duty_rollout ENABLE ROW LEVEL SECURITY;
ALTER TABLE halaqati_stability_private.session_duty_observations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.session_duty_rollout, halaqati_stability_private.session_duty_observations FROM PUBLIC,anon,authenticated;
CREATE OR REPLACE FUNCTION halaqati_stability_private.session_duty_enabled() RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $fn$
 SELECT auth.uid() IS NOT NULL AND coalesce(public."current_role"()::text IN ('admin','supervisor','teacher'),false)
 AND coalesce((SELECT enabled FROM halaqati_stability_private.session_duty_rollout WHERE singleton),false)
$fn$;
CREATE OR REPLACE FUNCTION halaqati_stability_private.read_session_duty(p_session_id uuid) RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $fn$
DECLARE v_session public.sessions%rowtype; v_halaqa public.halaqas%rowtype;
BEGIN
 IF NOT halaqati_stability_private.session_duty_enabled() THEN RAISE EXCEPTION 'سجل المقرر التاريخي غير متاح' USING ERRCODE='42501'; END IF;
 SELECT * INTO v_session FROM public.sessions WHERE id=p_session_id;
 IF NOT FOUND OR NOT coalesce(public.can_manage_halaqa(v_session.halaqa_id),false) THEN RAISE EXCEPTION 'الجلسة خارج النطاق' USING ERRCODE='42501'; END IF;
 SELECT * INTO v_halaqa FROM public.halaqas WHERE id=v_session.halaqa_id;
 IF NOT FOUND OR NOT coalesce(public.assoc_ok(v_halaqa.association_id),false) THEN RAISE EXCEPTION 'الجلسة خارج النطاق' USING ERRCODE='42501'; END IF;
 RETURN jsonb_build_object('version',1,'session_id',p_session_id,'session_date',v_session.session_date,
  'source','observed_before_recitation','rows',coalesce((SELECT jsonb_agg(jsonb_build_object(
    'student_id',o.student_id,'plan_id',o.plan_id,'activity_key',o.activity_key,'plan_updated_at',o.plan_updated_at,
    'student_track',o.student_track,'captured_at',o.captured_at,'duty',o.duty)
    ORDER BY o.student_id,o.plan_id,o.activity_key) FROM halaqati_stability_private.session_duty_observations o WHERE o.session_id=p_session_id AND o.session_date=v_session.session_date AND o.session_halaqa_id=v_session.halaqa_id),'[]'::jsonb));
END $fn$;
CREATE OR REPLACE FUNCTION halaqati_stability_private.capture_session_duty(p_session_id uuid,p_rows jsonb) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $fn$
DECLARE v_session public.sessions%rowtype; v_halaqa public.halaqas%rowtype; v_student public.students%rowtype; v_plan public.smart_plans%rowtype;
 v_row jsonb; v_duty jsonb; v_sid uuid; v_pid uuid; v_key text; v_revision timestamptz; v_keys jsonb; v_pages numeric;
 v_skipped integer:=0; v_inserted integer:=0; v_n integer;
BEGIN
 IF NOT halaqati_stability_private.session_duty_enabled() THEN RAISE EXCEPTION 'سجل المقرر التاريخي غير متاح' USING ERRCODE='42501'; END IF;
 IF jsonb_typeof(p_rows) IS DISTINCT FROM 'array' OR octet_length(p_rows::text)>2000000 THEN RAISE EXCEPTION 'حمولة المقرر غير صالحة' USING ERRCODE='22023'; END IF;
 IF jsonb_array_length(p_rows)>512 THEN RAISE EXCEPTION 'تجاوز عدد المقررات الحد المسموح' USING ERRCODE='22023'; END IF;
 -- The same row lock is used by rc_finish_session_v13, so no creation after a concurrent close.
 SELECT * INTO v_session FROM public.sessions WHERE id=p_session_id FOR UPDATE;
 IF NOT FOUND OR NOT coalesce(public.can_manage_halaqa(v_session.halaqa_id),false) THEN RAISE EXCEPTION 'الجلسة خارج النطاق' USING ERRCODE='42501'; END IF;
 SELECT * INTO v_halaqa FROM public.halaqas WHERE id=v_session.halaqa_id;
 IF NOT FOUND OR NOT coalesce(public.assoc_ok(v_halaqa.association_id),false) OR NOT coalesce(public.assoc_writable(v_halaqa.association_id),false) THEN RAISE EXCEPTION 'الجمعية خارج النطاق' USING ERRCODE='42501'; END IF;
 IF v_session.status<>'open' OR v_session.session_date IS DISTINCT FROM (clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date OR coalesce((v_session.activity_data->>'archived')::boolean,false) OR v_session.session_type::text NOT IN ('tasmee','sard','review','test') OR coalesce(v_halaqa.halaqa_type,'regular')<>'regular' THEN
  RAISE EXCEPTION 'لا يمكن إنشاء لقطة جديدة لجلسة مغلقة أو غير مؤهلة' USING ERRCODE='PT409';
 END IF;
 FOR v_row IN SELECT value FROM jsonb_array_elements(p_rows) LOOP
  IF jsonb_typeof(v_row) IS DISTINCT FROM 'object' THEN RAISE EXCEPTION 'مقرر غير صالح' USING ERRCODE='22023'; END IF;
  v_sid:=(v_row->>'student_id')::uuid; v_pid:=(v_row->>'plan_id')::uuid; v_key:=v_row->>'activity_key';
  v_revision:=(v_row->>'plan_updated_at')::timestamptz;
  v_duty:=v_row->'duty';
  IF v_sid IS NULL OR v_pid IS NULL OR v_revision IS NULL OR v_key IS NULL OR v_key NOT IN ('hifz','sard','review','tathbit')
    OR jsonb_typeof(v_duty) IS DISTINCT FROM 'object' THEN RAISE EXCEPTION 'مقرر غير صالح' USING ERRCODE='22023'; END IF;
  SELECT * INTO v_student FROM public.students WHERE id=v_sid;
  IF NOT FOUND OR v_student.halaqa_id IS DISTINCT FROM v_session.halaqa_id OR NOT coalesce(public.assoc_ok(v_student.association_id),false) THEN RAISE EXCEPTION 'الطالب خارج نطاق الجلسة' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_plan FROM public.smart_plans WHERE id=v_pid;
  IF NOT FOUND OR v_plan.halaqa_id IS DISTINCT FROM v_session.halaqa_id OR NOT coalesce(
      (v_plan.scope_type='student' AND v_plan.student_id=v_sid) OR
      (v_plan.scope_type='category' AND v_plan.category_id=v_student.category_id) OR v_plan.scope_type='halaqa',false)
  THEN RAISE EXCEPTION 'الخطة خارج نطاق الطالب' USING ERRCODE='42501'; END IF;
  -- The first confirmed observation stays unchanged on replay, even if the plan is later edited.
  IF EXISTS(SELECT 1 FROM halaqati_stability_private.session_duty_observations WHERE session_id=p_session_id AND student_id=v_sid AND plan_id=v_pid AND activity_key=v_key) THEN CONTINUE; END IF;
  IF v_student.status<>'active' OR v_plan.status<>'active' OR v_plan.updated_at IS DISTINCT FROM v_revision OR v_session.session_date NOT BETWEEN v_plan.start_date AND v_plan.end_date
    OR EXISTS(SELECT 1 FROM public.recitation_entries WHERE session_id=p_session_id AND student_id=v_sid) THEN v_skipped:=v_skipped+1; CONTINUE; END IF;
  v_keys:=v_duty->'line_keys'; v_pages:=(v_duty->>'pages')::numeric;
  -- Only exact QCF evidence is frozen; missing line keys do not become an invented assignment.
  IF jsonb_typeof(v_keys) IS DISTINCT FROM 'array' OR v_pages IS NULL OR NOT(v_pages>0 AND v_pages<=604)
    OR (v_duty->>'kind') IS DISTINCT FROM v_key THEN RAISE EXCEPTION 'نطاق المقرر غير صالح' USING ERRCODE='22023'; END IF;
  IF jsonb_array_length(v_keys) NOT BETWEEN 1 AND 9060 OR abs(v_pages-jsonb_array_length(v_keys)::numeric/15)>0.01
     OR EXISTS(SELECT 1 FROM jsonb_array_elements(v_keys) j WHERE jsonb_typeof(j) IS DISTINCT FROM 'string' OR
        CASE WHEN j#>>'{}' ~ '^[1-9][0-9]{0,2}:([1-9]|1[0-5])$' THEN split_part(j#>>'{}',':',1)::int NOT BETWEEN 1 AND 604 ELSE true END)
     OR jsonb_array_length(v_keys)<>(SELECT count(DISTINCT x) FROM jsonb_array_elements_text(v_keys) x)
    THEN RAISE EXCEPTION 'مفاتيح QCF غير صالحة' USING ERRCODE='22023'; END IF;
  -- Rebuild a minimal payload; never store arbitrary client notes, names or hidden fields.
  INSERT INTO halaqati_stability_private.session_duty_observations(session_id,student_id,plan_id,activity_key,session_date,session_halaqa_id,plan_updated_at,student_track,actor_id,duty)
  VALUES(p_session_id,v_sid,v_pid,v_key,v_session.session_date,v_session.halaqa_id,v_revision,v_student.track_code,auth.uid(),
    jsonb_build_object('kind',v_duty->>'kind','pages',v_pages,'line_keys',v_keys))
  ON CONFLICT DO NOTHING;
  GET DIAGNOSTICS v_n=ROW_COUNT; v_inserted:=v_inserted+v_n;
 END LOOP;
 RETURN halaqati_stability_private.read_session_duty(p_session_id)||jsonb_build_object('inserted',v_inserted,'skipped',v_skipped);
END $fn$;
REVOKE ALL ON FUNCTION halaqati_stability_private.session_duty_enabled(),halaqati_stability_private.read_session_duty(uuid),halaqati_stability_private.capture_session_duty(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT USAGE ON SCHEMA halaqati_stability_private TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.session_duty_enabled(),halaqati_stability_private.read_session_duty(uuid),halaqati_stability_private.capture_session_duty(uuid,jsonb) TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_session_duty_capabilities() RETURNS jsonb
LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $fn$ SELECT jsonb_build_object('version',1,'enabled',halaqati_stability_private.session_duty_enabled()) $fn$;
CREATE OR REPLACE FUNCTION public.rc_stability_session_duties(p_session_id uuid) RETURNS jsonb
LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $fn$ SELECT halaqati_stability_private.read_session_duty(p_session_id) $fn$;
CREATE OR REPLACE FUNCTION public.rc_stability_capture_session_duties(p_session_id uuid,p_rows jsonb) RETURNS jsonb
LANGUAGE sql SECURITY INVOKER SET search_path='' AS $fn$ SELECT halaqati_stability_private.capture_session_duty(p_session_id,p_rows) $fn$;
REVOKE ALL ON FUNCTION public.rc_stability_session_duty_capabilities(),public.rc_stability_session_duties(uuid),public.rc_stability_capture_session_duties(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_session_duty_capabilities(),public.rc_stability_session_duties(uuid),public.rc_stability_capture_session_duties(uuid,jsonb) TO authenticated;

-- Source: mushaf_revision_scope.sql
CREATE OR REPLACE FUNCTION public.aa_mushaf_marks_guard_v1()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare old_m jsonb; m jsonb; changed boolean:=false; k text; keys jsonb; extra_pages int[]:='{}'::int[];
 -- Numeric metadata only: pinned DK word counts and pinned QCF4 page/ayah lines.
 -- Regenerate/check with source/scripts/dk/generate_word_scope.py.
 word_scope constant bytea := decode('AAEiBAABMwQAAUQCAAFEAwABVQQAAVYDAAFoCQACMwEAAjQHAAJFCAACVgwAAngIAAMSCwADIwwAAzQLAANWCgADZwwAA3gLAAOJBwADmxMAA70QAAPeBwAD7wsABBIRAAQjBgAENRMABFgZAASJCwAEnBcABM4UAATvDQAFFCIABUknAAWbFAAFvQ0ABd8TAAYTHAAGNQ8ABlYMAAZpFgAGmg0ABqwSAAbOEwAG7wsABxIRAAcjCgAHRQ0AB1cSAAd4CAAHiQcAB5oKAAe7CAAHzAgAB94LAAfvEwAIExIACDQKAAhFDAAIZggACHcHAAiLGgAIvA4ACM0HAAjfEgAJExQACTUSAAlYHAAJnzsAChMYAAo1DwAKVw0ACngMAAqJCQAKmxQACs4XAArvEgALEhEACyQYAAtFCgALZwsAC3olAAu9EwAL3xcADBEJAAwjCwAMNRgADGgXAAyKDQAMqwoADL8dAA0SDwANOTEADZoNAA2+HAAN7woADhMaAA5GGwAOeh4ADqsLAA6/GwAPEhEADyMJAA9GGQAPaBIAD5oMAA+rCgAPzQoAD98WABAZSgAQmgwAELwMABDPGQAREhMAESQRABFGEgARaiEAEawRABHOEgAR7xEAEhQfABJHHgASeAwAEpoOABKrCwASvhgAEu8KABMTHwATNQ8AE1YLABNoEgATihMAE6wWABPfHgAUEg4AFCQRABRGEAAUaBIAFIkJABSbEAAUvhsAFO8PABUSDwAVJR8AFWcTABWJCgAVmg4AFb4eABXvDwAWExUAFjgtABaMIgAWzyAAFxIOABcjBwAXNRMAF1cRABd7HwAXvREAF94GABfvCgAYEg0AGCMMABhECgAYVgkAGGgYABiKFAAYvAsAGM0NABjuCQAY/wkAGRUrABlYHwAZmgwAGawXABneEAAZ7wsAGhMWABo0EgAaVg4AGmkZABqcHQAazgsAGu8OABsXMwAbeyUAG7wIABvOEAAb7w0AHBIQABwkDgAcRyAAHI0sABzfEQAdGEEAHYoRAB2+GwAd7w0AHhMZAB40BgAeRQ8AHlgWAB6JDgAen0kAHxQdAB9IGgAfiQwAH6wYAB/eDgAf7wgAIBMZACBFEQAgZw4AIHkMACCaCwAgrA8AIM0MACDvEQAhEhQAISQUACFaMQAhrR4AId8WACITGQAiOjkAIqwQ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AW53CQFuiAkBbpoKAW6sDQFuzQkBbt4FAW7vDAFvMwEBbzMEAW80BgFvRQsBb1YLAW9nCAFvdwsBb4gIAW+JBQFvmQgBb5oEAW+qBgFvqwgBb7wGAW/MBwFv3QcBb94FAW/vCgFv/wcBcBEGAXASCwFwIwgBcDMFAXBECQFwVQUBcFYFAXBmBwFwdwkBcIgIAXCZBQFwmgcBcKoGAXC7BgFwvAcBcM0IAXDeBwFw7gQBcO8FAXD/BQFxEQcBcRIMAXEjBgFxMwcBcUUJAXFVCAFxZgMBcWYEAXF3AwFxeRUBcZoHAXGrCwFxvAgBccwFAXHNBAFx3QMBcd0DAXHuBAFx7gMBcf8EAXH/AgFyEQgBciIGAXIjDQFyRAMBckQFAXJVAwFyVggBcmYFAXJ3BAFydwYBcogGAXKJBQFymQQBcpoGAXKrBQFyuwMBcrwGAXLMBAFyzQQBct0EAXLeBAFy7wgBcv8GAXMRBgFzEgUBcyIGAXMjBAFzMwYBczQGAXNEAwFzRQMBc1UGAXNWBwFzZgQBc2cDAXN3BAFzeAYBc4gEAXOJBAFzmQQBc5kDAXOaBwFzqwgBc7sFAXO8BAFzzAcBc90EAXPdAwFz3gsBc+8DAXP/BQF0EQYBdBIHAXQiBAF0IwUBdDMIAXQ0BQF0RQkBdFUGAXRmBAF0ZwgBdHcFAXR4AwF0iAcBdIkEAXSZAwF0mgsBdKsFAXS7BAF0zAQBdMwDAXTdBQF03QMBdO4CAXTuBgF0/wkBdREFAXURAwF1EgoBdTMFAXUzAwF1NAcBdUQEAXVVAwF1VgsBdWYFAXV3AwF1dwQBdYgFAXWIAwF1mQQBdZoGAXWqBQF1qwsBdbwJAXXNBwF13gMBde8KAXX/BQF2EQQBdhIHAXYiBAF2IgMBdiMLAXZEBAF2RQsBdlYIAXZmBQF2dwUBdncDAXaIBAF2iAMBdokGAXaaCAF2qgUBdqsEAXa7BgF2vAQBdswDAXbNCwF23gYBdu4DAXb/CQF3EQUBdxIFAXcjCQF3NAkBd0QFAXdFCgF3ZggBd2cFAXd3BAF3eAQBd4gFAXeJAwF3mQQBd5oJAXerBQF3uwYBd7wFAXfNBwF33QUBd94EAXfuAgF37wQBd/8FAXgRBgF4EgcBeCMEAXgzBAF4NAUBeEQEAXhVCQF4ZgMBeGcGAXh3BwF4iAQBeIgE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Ab+JBAG/mQYBv6oEAb+qBAG/qwMBv7sDAb+7AwG/zAUBv8wDAb/dBwG/3gQBv+4DAb/vBQG//wcBwBEEAcASBwHAIgQBwCMFAcAzBQHANAYBwEQDAcBFBgHAVQUBwGYEAcBnBgHAdwQBwHgGAcCIBAHAmQYBwJoHAcCqBQHAuwQBwLsEAcDMBQHAzQQBwN0FAcDuBAHA7wUBwP8FAcERBAHBEQQBwRIFAcEiBAHBIwQBwTMDAcE0BAHBRAUBwUUGAcFVBQHBZgQBwWYEAcF3AwHBdwMBwXgGAcGIBAHBiQQBwZkDAcGZBAHBqgQBwasHAcG7BQHBzAYBwcwFAcHdAwHB3xoBwhEEAcIRAwHCIgcBwiMFAcIzAwHCNAQBwkQDAcJFAwHCVQQBwlYFAcJnCgHCeAUBwokFAcKZBAHCmgMBwqoDAcK7BAHCvAQBwswEAcLNBAHC3QQBwu4FAcLvBQHC/wUBwxEDAcMRBAHDIgQBwyIDAcMjBAHDMwQBw0QEAcNEBAHDVQQBw1UDAcNWBAHDZgMBw2cEAcN3BQHDiAQBw4gEAcOZBQHDmgYBw6oEAcOrBQHDvAYBw8wEAcPNBQHD3gYBw+4FAcPvBAHD/wQBxBEEAcQRAgHEEgQBxCIFAcQjCgHERAQBxEQEAcRVAwHEVQQBxGYFAcRmBgHEdwMBxHcDAcSIAwHEiAYBxJkEAcSZBAHEmgUBxKoDAcS7BAHEuwQBxLwDAcTMAgHEzQYBxN0EAcTeAwHE7gYBxP8DAcT/BAHFMwQBxTMGAcVECgHFRQoBxVYIAcVnDAHFeAoBxYkPAcWaBwHFqwoBxbwGAcXMCAHF3QcBxd4HAcXvCgHF/wgBxhELAcYSBwHGIwUBxjQGAcZFBwHGVxcBxngPAcaLIAHGzAkBxt8eAccSEAHHIw0Bx0UJAcdVBwHHZgYBx2cLAcd4BgHHiQkBx5oPAce7CAHHvAQBx8wEAcfNBwHH3gYBx+8LAcf/BgHIEQoByCMOAcg0CAHIRAUByFUFAchWCAHIZwYByHcFAch4BwHIiQQByJkFAciaBwHIqgUByLsEAci8BAHIzAQByM0KAcjeCwHI/wsByREKAckSBgHJIwYByTMLAclEBwHJRQQByVUDAclWCQHJZggByWcJAcl4CQHJiQQByZkGAcmbDgHJvAoBycwFAcnNBgHJ3QYByd4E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AkSqAgJEqgICRKoDAkSrAwJEuwMCRLsDAkTMAwJEzAMCRMwDAkTdAgJE3QUCRN4DAkTuAwJE7gMCRP8DAkT/AwJFEQUCRREEAkUSAwJFIgMCRSIDAkUzBAJFMwICRTQHAkVEAwJFVQYCRVYGAkVmBgJFZwQCRXcDAkV3AwJFiAQCRYgEAkWJAwJFmQUCRZoFAkWqAwJFqwUCRbsDAkW8BgJFzAQCRc0DAkXdBQJF3gMCRe4GAkX/AwJF/wQCRjMCAkYzAwJGMwQCRkQCAkZEAwJGRAQCRlUCAkZVAgJGVQMCRmYDAkZmAwJGZwQCRncDAkZ4BQJGiAQCRokCAkaZBQJGmgYCRqoEAkarBAJGuwQCRrwCAkbMAwJGzQYCRt0DAkbdAgJG3gUCRu4DAkbvBAJG/wUCRxEDAkcRAgJHEQICRxICAkciBgJHIwUCRzQKAkdFDgJHVgkCR2cPAkeqAgJHqgICR6oCAke7AgJHuwICR7sDAkfMAgJHzAMCR8wCAkfdBQJH3QQCR94FAkfuBAJH7gMCR/8EAkf/BgJIEQUCSBEGAkgiBAJIIgMCSDMCAkgzAwJIMwICSEQEAkhEBQJIVQYCSFYGAkhmAwJIZwQCSHcEAkh4BAJIiAICSIgDAkiZBAJImQUCSKoEAkiqAwJIqwMCSLsEAki8CQJIzAQCSN0FAkjeBAJI7gMCSO4FAkj/CQJJMwICSTMDAkkzBAJJNAQCSUQDAklEAwJJRQQCSVUEAklVAgJJVQMCSWYDAklmAwJJZgMCSWcCAkl3AgJJdwICSXcEAkl4BAJJiAQCSYgDAkmZAwJJmQQCSZkFAkmqBAJJqgQCSasEAkm7AwJJuwICSbsCAknMAgJJzAICScwDAknNAwJJ3QUCSd0CAkneAgJJ7gYCSe8DAkn/AgJJ/wQCShECAkoRBAJKRAMCSkQDAkpFAwJKVQMCSlUDAkpmAwJKZgMCSmcDAkp3AwJKdwMCSogDAkqIAwJKiQMCSpkEAkqZAwJKqgICSqoDAkqqAwJKuwQCSrsGAkq8AwJKzAMCSswEAkrdBQJK3QUCSu4CAkruBQJK7wUCSv8IAkszAwJLMwMCSzQDAktEAwJLRQUCS1UGAktWBAJLZgYCS3cEAkt3AwJLeAICS4gDAkuIBAJLiQQCS5kDAkuaBAJLqgUCS6sGAku7CQJL7gICS+4GAkv/BQJL/wUCTBECAkwRBQJMEgYCTCIEAkwiAgJMMwMCTDMEAkw0BwJMRAcCTFUIAkxWBgJMZgQCTGcHAkx3BgJMiAQCTIgCAkyIAgJMmQQCTJkDAkyaBQJMqgQCTKsGAky8AwJMzAQCTM0IAkzdBAJM7gYCTO8GAkz/BAJNEQYCTRIDAk0iBgJNVQMCTVUDAk1VAwJNZgQCTWYDAk1nCAJNeAUCTYgEAk2JBAJNmQYCTZoDAk2qAgJNqgUCTbsFAk27BgJNvAMCTcwDAk3MAwJN3QQCTd0EAk3eBgJN7gQCTf8EAk3/AwJOEQkCTkQDAk5EAgJORAICTlUDAk5VAwJOVgQCTmYGAk5nCQJOeAoCTooOAk6rDgJOvAQCTswEAk7MAwJO3QMCTt0DAk7eBAJO7gICTu4FAk7vBAJO/wQCTv8DAk8zAgJPMwQCTzMCAk9EBgJPRAQCT1UEAk9VBQJPVgQCT2YDAk9nBgJPdwMCT3cDAk+IAwJPiAMCT4gDAk+ZAgJPmQQCT8wEAk/MAwJPzQMCT90DAk/dAwJP7gMCT+4JAk//AgJP/wQCT/8DAlARAgJQEQQCUBIGAlAiBAJQIgQCUDMEAlAzAwJQNAUCUEQDAlB3BAJQdwMCUHgCAlCIAwJQiAQCUIkGAlCZBgJQmgMCUKoCAlCqAwJQqwQCULsDAlC7AwJQvAICUMwCAlDMAgJQzQYCUN0EAlDeBAJQ7gQCUP8EAlD/AwJREQQCUREEAlEiAwJRIgQCUVUBAlFVAgJRVQICUVUDAlFmBgJRZgYCUXcDAlF3BgJReAUCUYgDAlGJBAJRmQMCUZoFAlGqAwJRqwsCUbwKAlHNBQJR3QUCUd4EAlHuBAJR7wYCUf8FAlISCQJSIgQCUiMFAlIzBAJSNAMCUkQFAlJVAwJSVQICUogEAlKIBAJSiAMCUpkFAlKaBgJSqgQCUqoFAlK7BAJSuwICUrwCAlLMAwJSzAQCUt0CAlLdBgJS3QMCUu4EAlLvCQJS/wMCUxEGAlMRAwJTRAICU0QDAlNEAwJTVQMCU1UDAlNWAwJTZgMCU2cDAlN3BAJTdwQCU4gDAlOIAwJTiQcCU5oHAlOqAwJT3QMCU90DAlPdBAJT7gMCU+4EAlPuAgJT/wICU/8EAlP/AgJUEQICVBEGAlQSAwJUIgQCVCIDAlQzBAJUMwMCVDQCAlREBAJURQYCVFUFAlRVAgJUiAECVIgDAlSIBQJUmQUCVJoEAlSqBAJUqgMCVLsDAlS7BAJUzAQCVMwEAlT/BAJU/wMCVREDAlURAwJVEQQCVSIEAlUiAwJVIgMCVVUCAlVVAgJVVQMCVWYGAlVmBAJVdwkCVYgEAlWIBAJVuwUCVbsEAlW8AwJVzAMCVc0FAlXdBAJV3QMCVe4EAlXuAwJV7wMCVf8FAlX/AwJWEQQCVhEFAlYSBgJWIgMCViICAlYzAgJWMwUCVmYFAlZmBQJWdwYCVngJAlaIBQJWvAwCVswGAlbNAwJW3gsCVu8QAlcSEAJXIwkCVzUVAleIBAJXiAMCV4kEAleZAwJXmQQCV6oGAlerBgJXuwYCV+4CAlfuAgJX7wICV/8DAlf/AwJYEQQCWBEEAlgSBAJYIgcCWDMEAlgzBQJYZgECWGYCAlhmBAJYZwUCWHgEAliIBAJYiQQCWJkEAliZAgJYqgQCWKoCAljdAgJY3QMCWN0DAljeBAJY7gUCWO4CAlj/BAJY/wUCWTMBAlkzBAJZNAkCWXcEAll3BAJZiAQCWYgEAlmZBAJZmQMCWZoEAlmqAwJZqgMCWd0HAlneBQJZ7gQCWf8EAln/AwJaMwICWjMEAlpEBAJaRQcCWogEAlqJBAJamQUCWpoCAlqqBQJauwMCWrsCAlruAwJa7gMCWv8EAlszAwJbMwQCW0QFAltEBQJbVQUCW1UEAluIBQJbiQcCW5oHAlvdBQJb3QYCW+4EAlvuAwJb/wUCXDMEAlwzAgJcMwQCXEQFAlx3BAJcdwQCXHgFAlyIBQJcmQUCXMwEAlzMAgJczQICXN0EAlzeBQJc/wM=', 'base64');
 surah_prefix constant int[] := array[0,7,293,493,669,789,954,1160,1235,1364,1473,1596,1707,1750,1802,1901,2029,2140,2250,2348,2483,2595,2673,2791,2855,2932,3159,3252,3340,3409,3469,3503,3533,3606,3660,3705,3788,3970,4058,4133,4218,4272,4325,4414,4473,4510,4545,4583,4612,4630,4675,4735,4784,4846,4901,4979,5075,5104,5126,5150,5163,5177,5188,5199,5217,5229,5241,5271,5323,5375,5419,5447,5475,5495,5551,5591,5622,5672,5712,5758,5800,5829,5848,5884,5909,5931,5948,5967,5993,6023,6043,6058,6079,6090,6098,6106,6125,6130,6138,6146,6157,6168,6176,6179,6188,6193,6197,6204,6207,6213,6216,6221,6225,6230,6236];
 scope_changed boolean:=false; has_lines boolean:=false;
 mark jsonb; parts text[]; segment text; s int; a int; g int; w int; pg int; offs int; lines int;
 ranges int4range[]:='{}'; left_g int; right_g int; old_by_id jsonb:='{}';
begin
 m:=new.selection_data->'mushaf_marks_v1';
 if tg_op='UPDATE' then
  old_m:=old.selection_data->'mushaf_marks_v1';
  -- Compare the authoritative scope, not display labels or derived scores.
  foreach k in array array['student_id','session_id','activity_type','input_method','start_surah','start_ayah','end_surah','end_ayah','start_page','end_page','pages_count','selected_surahs'] loop
   if to_jsonb(old)->k is distinct from to_jsonb(new)->k then changed:=true; end if;
  end loop;
  foreach k in array array['qcf_line_keys','quran_segments','selected_juz','selected_surahs','quran_traversal_direction'] loop
   if coalesce(old.selection_data->k,'[]'::jsonb) is distinct from coalesce(new.selection_data->k,'[]'::jsonb) then changed:=true; end if;
  end loop;
  scope_changed:=changed;
  if old.mistakes is distinct from new.mistakes or old.prompts is distinct from new.prompts then changed:=true; end if;
  if old_m is not null and m is null then
   -- A known, explicitly cleared record may leave the marks contract when its scope changes.
   -- Keep the empty revision on note-only edits; never discard unknown formats or historical limit flags.
   if changed and old_m->>'version'='1' and old_m->>'scheme'='qcf_v2_saw'
      and old_m->'marks'='[]'::jsonb
      and coalesce(old.selection_data->'over_limit_pages','[]'::jsonb)='[]'::jsonb then
    return new;
   end if;
   if changed then raise exception 'mushaf marks exist; update app before editing range or counts' using errcode='PT409'; end if;
   new.selection_data:=jsonb_set(new.selection_data,'{mushaf_marks_v1}',old_m,true);
   if old.selection_data ? 'over_limit_pages' then
    new.selection_data:=jsonb_set(new.selection_data,'{over_limit_pages}',old.selection_data->'over_limit_pages',true);
   else new.selection_data:=new.selection_data-'over_limit_pages'; end if;
   return new;
  end if;
 end if;
 if m is null then return new; end if;
 if jsonb_typeof(m) is distinct from 'object' or m->>'version' is distinct from '1' or m->>'scheme' is distinct from 'qcf_v2_saw'
 or new.activity_type::text='tilawah' or coalesce(m->>'revision','') !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
 or not (m ? 'base_revision') or jsonb_typeof(m->'marks') is distinct from 'array'
 or jsonb_typeof(new.selection_data->'over_limit_pages') is distinct from 'array' then
  raise exception 'unsupported mushaf marks; update app' using errcode='PT409';
 end if;
 if jsonb_array_length(m->'marks')>12000 or octet_length(m::text)>1500000 then raise exception 'mushaf mark payload too large' using errcode='22023'; end if;
 if old_m is not null then
  if old_m->>'version' is distinct from '1' then raise exception 'unsupported existing mushaf marks' using errcode='PT409'; end if;
  if old_m->>'revision'=m->>'revision' then
   if changed or old_m is distinct from m or old.selection_data->'over_limit_pages' is distinct from new.selection_data->'over_limit_pages'
       then
    raise exception 'mushaf revision reused with different content' using errcode='PT409';
   end if;
   return new;
  end if;
  if m->>'base_revision' is distinct from old_m->>'revision' then
   raise exception 'mushaf marks changed on another device; reload before editing' using errcode='PT409';
  end if;
 elsif tg_op='UPDATE' and m->>'base_revision' is not null then
  raise exception 'unknown base revision; reload before editing' using errcode='PT409';
 end if;
 -- Ordered first/last pages are not extrema for reversed or explicit segments.
 -- Use exact page membership for a coherent ordered QCF selection, not its bounding interval.
 if jsonb_typeof(new.selection_data->'qcf_line_keys')='array' then
   keys:=new.selection_data->'qcf_line_keys';
   if jsonb_array_length(keys) between 1 and 9060
     and not exists(select 1 from jsonb_array_elements(keys) j where
       jsonb_typeof(j) is distinct from 'string' or
       case when (j#>>'{}') ~ '^[1-9][0-9]{0,2}:([1-9]|1[0-5])$'
         then split_part(j#>>'{}',':',1)::int not between 1 and 604 else true end)
   then
     has_lines:=true;
     if split_part(keys->>0,':',1)::int=new.start_page
        and split_part(keys->>(jsonb_array_length(keys)-1),':',1)::int=new.end_page
        and new.pages_count is not null
        and abs(new.pages_count-jsonb_array_length(keys)::numeric/15)<=0.01
        and jsonb_array_length(keys)=(select count(distinct v) from jsonb_array_elements_text(keys) v)
     then
       select coalesce(array_agg(distinct split_part(v,':',1)::int),'{}'::int[]) into extra_pages
       from jsonb_array_elements_text(keys) v;
     end if;
   end if;
 end if;
 -- Validate compact payload; no new public tables or permission grants.
 if exists(select 1 from jsonb_array_elements(m->'marks') x
   where jsonb_typeof(x) is distinct from 'object'
    or coalesce(x->>'id','') !~ '^([1-9][0-9]{0,2}):([1-9][0-9]{0,2}):([1-9][0-9]{0,2})$'
    or coalesce(x->>'type','') not in ('Mistake','Prompt')
    or coalesce(x->>'kind','') not in ('Word','Harakah','AyahStart')
    or coalesce(x->>'page','') !~ '^[1-9][0-9]{0,2}$'
    or coalesce(x->>'span','') !~ '^[0-9]{1,10}$'
    or case when coalesce(x->>'page','') ~ '^[1-9][0-9]{0,2}$' then
        (x->>'page')::int not between 1 and 604 or
        (new.start_page is not null and new.end_page is not null and
        case when cardinality(extra_pages)>0 then not ((x->>'page')::int=any(extra_pages))
              else (x->>'page')::int not between floor(least(new.start_page,new.end_page)) and ceil(greatest(new.start_page,new.end_page)) end)
       else true end
    or case when coalesce(x->>'span','') ~ '^[0-9]{1,10}$' then (x->>'span')::bigint>1000000000 else true end
    or case when coalesce(x->>'id','') ~ '^[1-9][0-9]{0,2}:' then split_part(x->>'id',':',1)::int>114 else true end
 ) or exists(select 1 from jsonb_array_elements(m->'marks') x group by x->>'id' having count(*)>1) then
  raise exception 'invalid mushaf mark' using errcode='22023';
 end if;
 -- Retained historical marks may predate exact canonical validation.
 if old_m is not null and not scope_changed then
  select coalesce(jsonb_object_agg(x->>'id',x),'{}') into old_by_id
  from jsonb_array_elements(old_m->'marks') x;
 end if;
 -- Parse scope only for new/changed marks; clearing or retaining a legacy record
 -- must not require migrating its historical evidence.
 if exists(select 1 from jsonb_array_elements(m->'marks') x where old_by_id->(x->>'id') is distinct from x) then
 -- Exact ayah segments are authoritative even when their page endpoints enclose gaps.
 if jsonb_typeof(new.selection_data->'quran_segments')='array' then
  for segment in select value from jsonb_array_elements_text(new.selection_data->'quran_segments') loop
   parts:=regexp_match(segment,'^([1-9][0-9]{0,2}):([1-9][0-9]{0,2})-([1-9][0-9]{0,2}):([1-9][0-9]{0,2}):(ascending|descending)$');
   if parts is null then
    if old_m is not null and not scope_changed and has_lines then ranges:='{}'; exit; end if;
    raise exception 'invalid quran segment' using errcode='22023';
   end if;
   s:=parts[1]::int; a:=parts[2]::int;
   if s>114 or a>surah_prefix[s+1]-surah_prefix[s] then raise exception 'invalid quran segment' using errcode='22023'; end if;
   left_g:=surah_prefix[s]+a;
   s:=parts[3]::int; a:=parts[4]::int;
   if s>114 or a>surah_prefix[s+1]-surah_prefix[s] then raise exception 'invalid quran segment' using errcode='22023'; end if;
   right_g:=surah_prefix[s]+a;
   if (parts[5]='ascending' and left_g>right_g) or (parts[5]='descending' and (left_g<right_g or parts[1]<>parts[3])) then
    raise exception 'invalid quran segment direction' using errcode='22023';
   end if;
   ranges:=array_append(ranges,int4range(least(left_g,right_g),greatest(left_g,right_g),'[]'));
  end loop;
 end if;
 -- Older ayah selections may lack explicit segments. Known endpoints still
 -- define exact scope, except line-only explicit selections (whose gaps are in QCF keys).
 if cardinality(ranges)=0 and new.input_method='ayahs'
    and new.start_surah between 1 and 114 and new.end_surah between 1 and 114
    and new.start_ayah between 1 and surah_prefix[new.start_surah+1]-surah_prefix[new.start_surah]
    and new.end_ayah between 1 and surah_prefix[new.end_surah+1]-surah_prefix[new.end_surah]
    and (new.selection_data->>'quran_traversal_direction' in ('FORWARD_QURAN','REVERSE_SURAH_ORDER','REVERSE_WITHIN_SURAH') or not has_lines) then
  left_g:=surah_prefix[new.start_surah]+new.start_ayah;
  right_g:=surah_prefix[new.end_surah]+new.end_ayah;
  if new.start_surah>new.end_surah then
   ranges:=array[int4range(left_g,surah_prefix[new.start_surah+1],'[]'),
     int4range(surah_prefix[new.end_surah]+1,right_g,'[]')];
   if new.start_surah>new.end_surah+1 then
    ranges:=array_append(ranges,int4range(surah_prefix[new.end_surah+1]+1,surah_prefix[new.start_surah],'[]'));
   end if;
  else ranges:=array[int4range(least(left_g,right_g),greatest(left_g,right_g),'[]')]; end if;
 end if;
 if cardinality(ranges)=0 and not has_lines and jsonb_typeof(keys)='array'
    and jsonb_array_length(keys)>0 and (old_m is null or scope_changed) then
  raise exception 'invalid mushaf line range' using errcode='22023';
 end if;
 if cardinality(ranges)=0 and not has_lines
    and (new.start_page is null or new.end_page is null) then
  raise exception 'missing mushaf mark range' using errcode='22023';
 end if;
 for mark in select value from jsonb_array_elements(m->'marks') loop
  if old_by_id->(mark->>'id')=mark then continue; end if;
  parts:=string_to_array(mark->>'id',':'); s:=parts[1]::int; a:=parts[2]::int; w:=parts[3]::int;
  if a>surah_prefix[s+1]-surah_prefix[s] then raise exception 'invalid mushaf ayah' using errcode='22023'; end if;
  g:=surah_prefix[s]+a; offs:=(g-1)*4;
  pg:=get_byte(word_scope,offs)*256+get_byte(word_scope,offs+1);
  lines:=get_byte(word_scope,offs+2);
  if w>get_byte(word_scope,offs+3) or pg<>(mark->>'page')::int then
   raise exception 'invalid mushaf word or page' using errcode='22023';
  end if;
  if new.input_method='surahs' and cardinality(new.selected_surahs)>0 and not(s=any(new.selected_surahs)) then
   raise exception 'mushaf ayah outside selected surahs' using errcode='22023';
  end if;
  if cardinality(ranges)>0 and not (g <@ any(ranges)) then
   raise exception 'mushaf ayah outside selected segments' using errcode='22023';
  end if;
  -- QCF4 range accounting and DK drawing use different line models.
  -- A legacy line-only selection grants the entire intersecting ayah, as in Android.
  if has_lines and not exists(select 1 from generate_series(lines / 16,lines % 16) l where
    keys ? (pg::text||':'||l::text)) then
   raise exception 'mushaf ayah outside selected lines' using errcode='22023';
  end if;
 end loop;
 end if;
 if exists(select 1 from jsonb_array_elements_text(new.selection_data->'over_limit_pages') p
  where case when p ~ '^[1-9][0-9]{0,2}$' then p::int not between 1 and 604
     or (cardinality(extra_pages)>0 and not (p::int=any(extra_pages)))
     else true end) then
  raise exception 'invalid mushaf over-limit page' using errcode='22023';
 end if;
 return new;
end $function$;
-- A BEFORE INSERT trigger cannot tell whether ON CONFLICT will actually insert.
-- Revision checks on an existing row stay in BEFORE UPDATE. A real insertion
-- with a base revision must fail (including after the target has been deleted).
CREATE OR REPLACE FUNCTION public.aa_mushaf_require_new_revision_on_insert_v1()
RETURNS trigger LANGUAGE plpgsql SET search_path TO '' AS $guard$
BEGIN
 IF NEW.selection_data->'mushaf_marks_v1'->>'base_revision' IS NOT NULL THEN
  RAISE EXCEPTION 'unknown base revision; reload before editing' USING ERRCODE='PT409';
 END IF;
 RETURN NEW;
END $guard$;
REVOKE ALL ON FUNCTION public.aa_mushaf_require_new_revision_on_insert_v1() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS aa_mushaf_require_new_revision_on_insert_v1 ON public.recitation_entries;
CREATE TRIGGER aa_mushaf_require_new_revision_on_insert_v1 AFTER INSERT ON public.recitation_entries
FOR EACH ROW EXECUTE FUNCTION public.aa_mushaf_require_new_revision_on_insert_v1();

COMMIT;
