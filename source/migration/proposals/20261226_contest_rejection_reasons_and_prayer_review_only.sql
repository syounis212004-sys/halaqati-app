-- REVIEW ONLY — DO NOT APPLY TO PRODUCTION WITHOUT EXPLICIT APPROVAL AND STAGING TEST.
-- Proposed extensions from HTML UI/UX Pro Max v2.0 (Contests & Prayer Tracking):
--   1. Structured rejection reason codes for donor/staff contest reviews.
--   2. Optional prayer-tracking contest category metadata (preserves existing contest RPCs).
-- Rollback plan: drop added columns/table only if no live rows depend on them.

begin;

-- 1. Optional rejection reason code alongside existing free-text reject_reason.
do $$
begin
  if exists (
    select 1 from information_schema.tables
    where table_schema = 'public' and table_name = 'donor_contests'
  ) then
    alter table public.donor_contests
      add column if not exists reject_reason_code text
        check (reject_reason_code is null or reject_reason_code in (
          'missing_conditions',
          'unclear_reward',
          'date_conflict',
          'scope_mismatch',
          'other'
        ));
  end if;
end $$;

-- 2. Reference lookup for prayer/sira contest categories (read-only for authenticated users).
create table if not exists public.contest_category_catalog (
  code text primary key,
  label_ar text not null,
  description_ar text not null default '',
  active boolean not null default true,
  sort_order int not null default 0,
  created_at timestamptz not null default now()
);

alter table public.contest_category_catalog enable row level security;
revoke all on public.contest_category_catalog from public, anon;
grant select on public.contest_category_catalog to authenticated;

drop policy if exists contest_category_catalog_read on public.contest_category_catalog;
create policy contest_category_catalog_read
  on public.contest_category_catalog
  for select to authenticated
  using (active = true);

insert into public.contest_category_catalog (code, label_ar, description_ar, sort_order) values
  ('prayer_tracking', 'مسابقة الصلاة', 'رصد الصلوات الخمس والالتزام بالمسجد', 10),
  ('sira', 'مسابقة السيرة', 'محاور السيرة النبوية والاختبارات المرتبطة بها', 20),
  ('quran_general', 'مسابقة قرآنية', 'الحفظ والمراجعة والسرد وفق خطط الحلقة', 30)
on conflict (code) do nothing;

commit;

-- After applying and verifying in staging, run:
-- NOTIFY pgrst, 'reload schema';
