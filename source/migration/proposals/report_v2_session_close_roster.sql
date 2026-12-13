-- REVIEW ONLY: capture server-observed roster at future, same-local-day close.
-- Matches the current rc_finish_session_v13 active primary/secondary roster rule.
-- Not a retroactive backfill, not a plan duty snapshot, and not proof of pre-close obligation.
-- Install only after review in a production-equivalent staging database.
begin;
create schema if not exists halaqati_report_v2_private;
revoke all on schema halaqati_report_v2_private from public,anon,authenticated;
create table halaqati_report_v2_private.session_close_roster(
 capture_id bigint generated always as identity primary key,
 session_id uuid not null,
 circle_id uuid not null,
 session_date date not null,
 session_kind text not null,
 observed_at timestamptz not null,
 event text not null check(event in ('captured','unavailable','reopened','identity_changed','deleted')),
 roster jsonb,
 roster_hash text,
 check((event='captured')=(roster is not null and roster_hash is not null)),
 check(roster is null or jsonb_typeof(roster)='array'),
 check(roster_hash is null or roster_hash=encode(sha256(convert_to(roster::text,'UTF8')),'hex'))
);
create index report_v2_close_roster_session on halaqati_report_v2_private.session_close_roster(session_id,capture_id desc);
alter table halaqati_report_v2_private.session_close_roster enable row level security;
revoke all on halaqati_report_v2_private.session_close_roster from public,anon,authenticated;
revoke all on sequence halaqati_report_v2_private.session_close_roster_capture_id_seq from public,anon,authenticated;
create function halaqati_report_v2_private.close_roster_immutable()
returns trigger language plpgsql security invoker set search_path='' as $$
begin raise exception 'close roster observation immutable' using errcode='55000'; end;
$$;
revoke all on function halaqati_report_v2_private.close_roster_immutable() from public,anon,authenticated;
create trigger report_v2_close_roster_immutable before update or delete or truncate
 on halaqati_report_v2_private.session_close_roster for each statement execute function halaqati_report_v2_private.close_roster_immutable();
create function halaqati_report_v2_private.capture_close_roster()
returns trigger language plpgsql security definer set search_path='' as $$
declare stamp timestamptz:=clock_timestamp(); entries jsonb; evt text; row_session public.sessions%rowtype;
begin
 if tg_op='DELETE' then row_session:=old; evt:='deleted';
 elsif tg_op='INSERT' then
  -- Imported/created-already-closed sessions cannot prove a close transition.
  if new.status::text is distinct from 'closed' then return null; end if;
  row_session:=new; evt:='unavailable';
 elsif (new.halaqa_id,new.session_date,new.session_type) is distinct from (old.halaqa_id,old.session_date,old.session_type)
  and old.status::text='closed' then
  row_session:=new; evt:='identity_changed';
 elsif old.status::text='closed' and new.status::text is distinct from 'closed' then
  row_session:=new; evt:='reopened';
 elsif old.status::text='open' and new.status::text='closed' then
  row_session:=new;
  if (new.halaqa_id,new.session_date,new.session_type) is distinct from (old.halaqa_id,old.session_date,old.session_type)
     or new.session_date is distinct from (stamp at time zone 'Asia/Gaza')::date
     or coalesce((new.activity_data->>'archived')='true',false)
  then evt:='unavailable';
  else
   -- One statement, bounded to avoid making a large circle unable to close a session.
   -- Current active secondary membership is deliberately the same rule as v13,
   -- not retroactively interpreted from dates or current primary membership.
   select coalesce(jsonb_agg(jsonb_build_object('studentId',r.id,'primary',r.is_primary,'secondary',r.is_secondary) order by r.id),'[]'::jsonb)
   into entries from (
    select st.id,(st.halaqa_id=new.halaqa_id) is_primary,
     exists(select 1 from public.student_halaqa_memberships m where m.student_id=st.id and m.halaqa_id=new.halaqa_id and m.status='active') is_secondary
    from public.students st where st.status='active' and
     (st.halaqa_id=new.halaqa_id or exists(select 1 from public.student_halaqa_memberships m where m.student_id=st.id and m.halaqa_id=new.halaqa_id and m.status='active'))
    order by st.id limit 10001
   ) r;
   if jsonb_array_length(entries)>10000 then evt:='unavailable'; entries:=null;
   else evt:='captured'; end if;
  end if;
 else return null;
 end if;
 insert into halaqati_report_v2_private.session_close_roster(session_id,circle_id,session_date,session_kind,observed_at,event,roster,roster_hash)
 values(row_session.id,row_session.halaqa_id,row_session.session_date,row_session.session_type::text,stamp,evt,entries,
 case when entries is not null then encode(sha256(convert_to(entries::text,'UTF8')),'hex') end);
 return null;
end;
$$;
revoke all on function halaqati_report_v2_private.capture_close_roster() from public,anon,authenticated;
create trigger report_v2_capture_close_roster after insert or update or delete on public.sessions
 for each row execute function halaqati_report_v2_private.capture_close_roster();
-- Internal evidence reader. A current closed session with identity matching its latest
-- capture is required. A historical session with no captured event remains unknown.
create function halaqati_report_v2_private.close_roster_at(p_session uuid)
returns jsonb language sql stable security invoker set search_path='' as $$
 select coalesce((
 select jsonb_build_object('state','observed_at_close','sessionId',s.id,'circleId',s.halaqa_id,'sessionDate',s.session_date,
 'observedAt',c.observed_at,'roster',c.roster,'rosterHash',c.roster_hash,'historicalObligation','unknown','official',false)
 from public.sessions s
 join lateral(select * from halaqati_report_v2_private.session_close_roster c where c.session_id=s.id order by capture_id desc limit 1)c on true
 where s.id=p_session and s.status::text='closed' and c.event='captured'
 and (c.circle_id,c.session_date,c.session_kind)=(s.halaqa_id,s.session_date,s.session_type::text)
 ),jsonb_build_object('state','unknown','historicalObligation','unknown','official',false))
$$;
revoke all on function halaqati_report_v2_private.close_roster_at(uuid) from public,anon,authenticated;
commit;
