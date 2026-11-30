-- Explicit manual completion only. Uses the existing invoker transition as the permission
-- and status gate; all writes are in the same transaction. No scheduled-job change.
begin;
create or replace function public.rc_finish_session_v13(p_session_id uuid,p_expected_status text)
returns jsonb language plpgsql security invoker set search_path=pg_catalog,public as $f$
declare
    s public.sessions%rowtype;
    result jsonb;
    roster uuid[];
    n_absent integer := 0;
    n_not_recited integer := 0;
begin
    if p_expected_status is distinct from 'open' then
        raise exception 'انتقال حالة الجلسة غير صالح' using errcode='22023';
    end if;
    select * into s from public.sessions where id=p_session_id for update;
    if not found then raise exception 'الجلسة غير متاحة' using errcode='42501'; end if;
    -- The existing function checks role, halaqa scope, archived status and expected status.
    result := public.rc_transition_session_v12(p_session_id,p_expected_status,'closed');
    if not coalesce((result->>'ok')::boolean,false) then raise exception 'تعذر إنهاء الجلسة'; end if;
    if s.status='closed' then return result; end if;
    select coalesce(array_agg(st.id),array[]::uuid[]) into roster
      from public.students st
     where st.status='active' and
       (st.halaqa_id=s.halaqa_id or exists (
           select 1 from public.student_halaqa_memberships m
            where m.student_id=st.id and m.halaqa_id=s.halaqa_id and m.status='active'
       ));
    -- Do not overwrite existing attendance, or create an absence contrary to saved recitation.
    insert into public.attendance_records(session_id,student_id,status,recorded_by)
    select s.id,st,'absent',auth.uid() from unnest(roster) as st
     where not exists(select 1 from public.attendance_records a where a.session_id=s.id and a.student_id=st)
       and not exists(select 1 from public.recitation_entries r where r.session_id=s.id and r.student_id=st)
    on conflict(session_id,student_id) do nothing;
    get diagnostics n_absent = row_count;
    if s.session_type::text in ('tasmee','sard','review','test','tajweed','tilawah') then
        insert into public.student_daily_notes(session_id,student_id,participation,created_by)
        select s.id,a.student_id,'halaqati:not_recited',auth.uid()
          from public.attendance_records a
         where a.session_id=s.id and a.student_id=any(roster) and a.status::text in ('present','late')
           and not exists(select 1 from public.recitation_entries r where r.session_id=s.id and r.student_id=a.student_id)
        on conflict(session_id,student_id) do update set participation=excluded.participation
         where public.student_daily_notes.participation is distinct from excluded.participation;
        get diagnostics n_not_recited = row_count;
    end if;
    return result || jsonb_build_object('auto_absent',n_absent,'auto_not_recited',n_not_recited);
end $f$;
revoke all on function public.rc_finish_session_v13(uuid,text) from public,anon,authenticated;
grant execute on function public.rc_finish_session_v13(uuid,text) to authenticated;
commit;
