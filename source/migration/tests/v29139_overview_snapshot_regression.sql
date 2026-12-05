\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
select set_config('test.session_id','12345678-0000-0000-0000-000000000010',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; x jsonb; begin
 x:=public.contest_v2_overview(c,0,1);
 if x->>'available' is distinct from 'true' or x->>'next_offset' is distinct from '1' or x->>'snapshot_at' is null then raise exception 'First page missing snapshot: %',x; end if;
 perform set_config('test.overview_first',x::text,false);
end $$;
reset role;
-- Change a fact in a separate transaction, then verify snapshot consistency.
update competition_v2_private.prayer_facts set status='in_mosque',mosque='Synthetic mosque',revision=revision+1
where student_key='40000000-0000-0000-0000-000000000002' and day=current_setting('test.delta_p_day')::date and prayer='fajr';
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; x jsonb; first jsonb:=current_setting('test.overview_first')::jsonb; begin
 x:=competition_v2_private.overview_compute(c,0,10000);
 if x->>'points' is not distinct from first->>'points' then raise exception 'Fixture did not change the live score'; end if;
end $$;
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; x jsonb; first jsonb:=current_setting('test.overview_first')::jsonb; begin
 x:=public.contest_v2_overview(c,1,1);
 if x->>'available' is distinct from 'true' or x->>'snapshot_at' is distinct from first->>'snapshot_at'
 or x->>'points' is distinct from first->>'points' or x#>>'{rows,0,student_key}'=first#>>'{rows,0,student_key}'
 then raise exception 'Live pages mixed snapshots: % %',first,x; end if;
end $$;
reset role;
-- A second session may not resume another session's page.
select set_config('test.session_id','12345678-0000-0000-0000-000000000011',false);
set role authenticated;
do $$ begin
 if public.contest_v2_overview(current_setting('test.delta_contest')::uuid,1,1)->>'restart_required' is distinct from 'true' then raise exception 'Cross-session page reused'; end if;
end $$;
reset role;
-- Expired snapshot cannot be resumed; first page obtains the current score.
select set_config('test.session_id','12345678-0000-0000-0000-000000000010',false);
update competition_v2_private.overview_snapshots set captured_at=clock_timestamp()-interval '4 minutes',expires_at=clock_timestamp()-interval '1 minute'
where actor_id=auth.uid() and session_id=(auth.jwt()->>'session_id')::uuid;
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; x jsonb; begin
 if public.contest_v2_overview(c,1,1)->>'restart_required' is distinct from 'true' then raise exception 'Expired page resumed'; end if;
 x:=public.contest_v2_overview(c,0,1);
 if x->>'available' is distinct from 'true' or x->>'points' is not distinct from current_setting('test.overview_first')::jsonb->>'points' then raise exception 'First page did not refresh'; end if;
end $$;
reset role;
-- Revoking the role invalidates every cached response without waiting for expiry.
begin;
update public.profiles set frozen=true where id=auth.uid();
set role authenticated;
do $$ begin
 if public.contest_v2_overview(current_setting('test.delta_contest')::uuid,0,1)->>'available' is distinct from 'false' then raise exception 'Frozen account read cached rank'; end if;
end $$;
reset role;
rollback;
select 'Overview snapshot: stable pages, session isolation, expiry, role revocation passed' as result;
