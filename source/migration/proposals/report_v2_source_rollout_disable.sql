-- Emergency rollback: disable new sources without deleting historical data.
begin;
revoke all on function public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text),
 public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text),
 halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer) from public,anon,authenticated,service_role;
revoke all on schema halaqati_report_v2_competition_api from public,anon,authenticated,service_role;
notify pgrst,'reload schema';
commit;
