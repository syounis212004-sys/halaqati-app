-- Explicit rollout, only after production-equivalent validation.
begin;
grant usage on schema halaqati_report_v2_competition_api to authenticated;
grant execute on function halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer) to authenticated;
grant execute on function public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text),
 public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text) to authenticated;
notify pgrst,'reload schema';
commit;
