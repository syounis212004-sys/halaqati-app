#!/usr/bin/env python3
"""Deterministic R3 migration candidate, guarded by captured live catalog fingerprints."""
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
AUDIT = ROOT / "docs/audits/stability-p0-r2-20261206"
CATALOG = json.loads((AUDIT / "LIVE_SECURITY_BASELINE.json").read_text())
POLICY = json.loads((AUDIT / "LIVE_POLICY_FINGERPRINTS.json").read_text())
TRIGGERS = json.loads((AUDIT / "LIVE_TRIGGER_FINGERPRINTS_R3.json").read_text())
FILES = ("track_history.sql", "khatm_approval.sql", "session_duty_observations.sql", "mushaf_revision_scope.sql")

def literal(value):
    return "'" + json.dumps(value, ensure_ascii=False, separators=(",", ":")).replace("'", "''") + "'::jsonb"

def sorted_rows(rows, *keys):
    return sorted(rows, key=lambda row: tuple(row[k] for k in keys))

def guard(name, sql, expected):
    return f" IF ({sql}) IS DISTINCT FROM {literal(expected)} THEN\n  RAISE EXCEPTION 'STABILITY_R3_DRIFT: {name}' USING ERRCODE='55000';\n END IF;\n"

def preflight():
    tabs = "select oid,relname,relrowsecurity,relforcerowsecurity from pg_class where relnamespace='public'::regnamespace and relname in ('recitation_entries','sessions','smart_plan_events','smart_plan_phase_states','smart_plan_phases','smart_plans','students')"
    names = ",".join("'" + f["name"] + "'" for f in CATALOG["functions"])
    expressions = [
        ("functions", f"""select jsonb_agg(jsonb_build_object('name',p.proname,'args',pg_get_function_identity_arguments(p.oid),'md5',md5(pg_get_functiondef(p.oid)),'config',to_jsonb(p.proconfig),'anon_execute',has_function_privilege('anon',p.oid,'EXECUTE'),'authenticated_execute',has_function_privilege('authenticated',p.oid,'EXECUTE'),'security_definer',p.prosecdef) order by p.proname,pg_get_function_identity_arguments(p.oid)) from pg_proc p where p.pronamespace='public'::regnamespace and p.proname in ({names})""", sorted_rows(CATALOG["functions"], "name", "args")),
        ("RLS", f"""with tabs as ({tabs}) select jsonb_agg(jsonb_build_object('table',relname,'rls',relrowsecurity,'force',relforcerowsecurity,'policy_count',(select count(*) from pg_policy where polrelid=t.oid)) order by relname) from tabs t""", sorted_rows(CATALOG["rls"], "table")),
        ("policies", f"""with tabs as ({tabs}) select jsonb_agg(jsonb_build_object('table',t.relname,'policy',p.polname,'roles',(select jsonb_agg(case when rr=0 then 'public' else (select rolname from pg_roles where oid=rr) end order by rr) from unnest(p.polroles) rr),'command',p.polcmd,'permissive',p.polpermissive,'using_md5',md5(coalesce(pg_get_expr(p.polqual,p.polrelid),'')),'check_md5',md5(coalesce(pg_get_expr(p.polwithcheck,p.polrelid),''))) order by t.relname,p.polname) from pg_policy p join tabs t on t.oid=p.polrelid""", sorted_rows(POLICY["policies"], "table", "policy")),
        ("triggers", f"""with tabs as ({tabs}) select jsonb_agg(jsonb_build_object('table',t.relname,'name',g.tgname,'enabled',g.tgenabled,'definition',pg_get_triggerdef(g.oid)) order by t.relname,g.tgname) from pg_trigger g join tabs t on t.oid=g.tgrelid where not g.tgisinternal""", sorted_rows(TRIGGERS["triggers"], "table", "name")),
        ("table grants", f"""with tabs as ({tabs}) select jsonb_agg(jsonb_build_object('table',t.relname,'role',r,'select',has_table_privilege(r,t.oid,'select'),'insert',has_table_privilege(r,t.oid,'insert'),'update',has_table_privilege(r,t.oid,'update'),'delete',has_table_privilege(r,t.oid,'delete')) order by t.relname,r) from tabs t cross join unnest(array['anon','authenticated']) r""", sorted_rows(POLICY["table_grants"], "table", "role")),
    ]
    return "DO $stability_r3_preflight$ BEGIN\n" + "".join(guard(*args) for args in expressions) + "END $stability_r3_preflight$;\n"

def build():
    header = """-- Halaqati 2.91.41 R3: consolidated forward-only CANDIDATE.
-- NOT approved for production; apply only to an isolated matching staging catalog.
-- First verify live-equivalent PostgREST, prior clients and rollback/recovery.
-- No rollout activation is performed by this script.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='180s';
SET LOCAL search_path=public,pg_catalog;
-- Prevent concurrent mutations/DDL on the affected relations during preflight and installation.
LOCK TABLE public.recitation_entries,public.sessions,public.smart_plan_events,public.smart_plan_phase_states,public.smart_plan_phases,public.smart_plans,public.students IN SHARE ROW EXCLUSIVE MODE;
"""
    return header + preflight() + "\n".join("-- Source: " + name + "\n" + (AUDIT / "candidate-sql" / name).read_text() for name in FILES) + "\nCOMMIT;\n"

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--preflight-only", action="store_true", help="emit read-only catalog assertion only")
    p.add_argument("--output", type=Path)
    args = p.parse_args()
    sql = preflight() if args.preflight_only else build()
    if args.output:
        args.output.write_text(sql)
    else:
        print(sql, end="")
