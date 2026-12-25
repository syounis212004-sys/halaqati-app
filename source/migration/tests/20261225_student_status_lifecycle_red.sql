-- Run after setup, before migration. Must fail because pause provenance is absent.
set role authenticated;
set request.jwt.claim.sub='20000000-0000-4000-8000-000000000001';
update public.students set status='inactive' where id='30000000-0000-4000-8000-000000000001';
do $$begin
  if not exists(select 1 from public.smart_plans p
      where p.id='40000000-0000-4000-8000-000000000001' and p.status='paused'
        and to_jsonb(p)->>'student_status_paused_at' is not null) then
    raise exception 'REGRESSION_STATUS_PAUSE_CAUSE_MISSING';
  end if;
end$$;
