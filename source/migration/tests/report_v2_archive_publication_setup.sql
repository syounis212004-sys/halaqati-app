\set ON_ERROR_STOP on
-- ONLY disposable local Supabase. Auth and Storage are real, domain scope is synthetic.
create table public.halaqas(id uuid primary key, active boolean not null, association_id uuid);
create table public.fixture_report_actors(id uuid primary key,role text not null,circle uuid,active boolean not null default true);
create function public."current_role"() returns text language sql stable security definer set search_path='' as $$
 select role from public.fixture_report_actors where id=auth.uid() and active
$$;
create function public.can_manage_halaqa(hid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.fixture_report_actors where id=auth.uid() and active and role in ('teacher','admin','supervisor') and circle=hid)
$$;
create function public.assoc_ok(uuid) returns boolean language sql stable as $$select true$$;
create function public.assoc_writable(uuid) returns boolean language sql stable as $$select true$$;
create schema halaqati_report_v2_private;
revoke all on schema halaqati_report_v2_private from public,anon,authenticated,service_role;
create table halaqati_report_v2_private.scope_revision(singleton boolean primary key check(singleton),revision bigint not null);
insert into halaqati_report_v2_private.scope_revision values(true,1);
alter table halaqati_report_v2_private.scope_revision enable row level security;
revoke all on halaqati_report_v2_private.scope_revision from public,anon,authenticated,service_role;
\ir ../proposals/report_v2_server_archive_stage.sql
\ir ../proposals/report_v2_archive_review_gate.sql
create schema halaqati_awards_private;
create schema competition_v2_private;
create schema halaqati_stability_private;
create table public.sessions(fixture_id integer);
create table public.attendance_records(fixture_id integer);
create table public.recitation_entries(fixture_id integer);
create table public.student_daily_notes(fixture_id integer);
create table public.smart_plans(fixture_id integer);
create table public.smart_plan_phases(fixture_id integer);
create table public.smart_plan_phase_states(fixture_id integer);
create table public.smart_plan_month_archives(fixture_id integer);
create table public.smart_plan_events(fixture_id integer);
create table public.smart_plan_health_daily(fixture_id integer);
create table public.student_goals(fixture_id integer);
create table public.student_points(fixture_id integer);
create table public.educational_assessments(fixture_id integer);
create table public.student_track_history(fixture_id integer);
create table public.student_badge_awards(fixture_id integer);
create table public.monthly_awards(fixture_id integer);
create table public.monthly_award_months(fixture_id integer);
create table public.monthly_award_exclusions(fixture_id integer);
create table halaqati_awards_private.runs(fixture_id integer);
create table halaqati_awards_private.global_runs(fixture_id integer);
create table halaqati_awards_private.results(fixture_id integer);
create table halaqati_awards_private.policies(fixture_id integer);
create table halaqati_awards_private.category_mapping(fixture_id integer);
create table halaqati_awards_private.qcf_ayah_layout(fixture_id integer);
create table halaqati_awards_private.scheduler_config(fixture_id integer);
create table competition_v2_private.config(fixture_id integer);
create table competition_v2_private.contests(fixture_id integer);
create table competition_v2_private.rules(fixture_id integer);
create table competition_v2_private.scopes(fixture_id integer);
create table competition_v2_private.participants(fixture_id integer);
create table competition_v2_private.participant_scope_snapshots(fixture_id integer);
create table competition_v2_private.recorders(fixture_id integer);
create table competition_v2_private.results(fixture_id integer);
create table competition_v2_private.result_versions(fixture_id integer);
create table competition_v2_private.prayer_facts(fixture_id integer);
create table competition_v2_private.prayer_overrides(fixture_id integer);
create table competition_v2_private.suspended_prayers(fixture_id integer);
create table competition_v2_private.reviews(fixture_id integer);
create table competition_v2_private.review_rows(fixture_id integer);
create table competition_v2_private.signoffs(fixture_id integer);
create table competition_v2_private.corrections(fixture_id integer);
create table halaqati_stability_private.session_duty_observations(fixture_id integer);
\ir ../proposals/report_v2_source_revision.sql
\ir ../proposals/report_v2_archive_publication.sql
insert into public.halaqas values ('00000000-0000-0000-0000-000000000011',true,null);
-- Assert new schema grants only, no previous-stage assertion suites.
do $acl$ begin
 if has_function_privilege('authenticated','public.report_v2_publication_claim(uuid)','EXECUTE')
 or has_function_privilege('anon','public.report_v2_download_authorize(uuid)','EXECUTE')
 or has_function_privilege('authenticated','public.report_v2_publication_commit(uuid,text,text,text)','EXECUTE')
 or has_table_privilege('service_role','halaqati_report_v2_private.published_artifact','INSERT')
 then raise exception 'publication ACL mismatch'; end if;
end $acl$;
