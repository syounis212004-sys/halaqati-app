-- Install after both candidate sources; default to disabled by ACL.
-- No existing report RPC, table or role policy is modified.
begin;
revoke all on function public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text),
 public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text),
 halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer)
 from public,anon,authenticated,service_role;
revoke all on schema halaqati_report_v2_competition_api from public,anon,authenticated,service_role;
create function public.report_v2_source_capabilities()
returns jsonb language sql stable security invoker set search_path='' as $$
 select jsonb_build_object('schemaVersion',1,'atomicSourcesEnabled',
 auth.uid() is not null
 and has_function_privilege(current_user,'public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text)','EXECUTE')
 and has_function_privilege(current_user,'public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text)','EXECUTE')
 and has_schema_privilege(current_user,'halaqati_report_v2_competition_api','USAGE')
 and has_function_privilege(current_user,'halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer)','EXECUTE'),
 'official',false)
$$;
revoke all on function public.report_v2_source_capabilities() from public,anon,authenticated,service_role;
grant execute on function public.report_v2_source_capabilities() to authenticated;
notify pgrst,'reload schema';
commit;
