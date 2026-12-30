-- Rollback for 20261230_sard_juz_approvals.sql
drop policy if exists sard_juz_approvals_delete on public.sard_juz_approvals;
drop policy if exists sard_juz_approvals_update on public.sard_juz_approvals;
drop policy if exists sard_juz_approvals_insert on public.sard_juz_approvals;
drop policy if exists sard_juz_approvals_select on public.sard_juz_approvals;
drop trigger if exists trg_sard_juz_approvals_updated_at on public.sard_juz_approvals;
drop table if exists public.sard_juz_approvals;
