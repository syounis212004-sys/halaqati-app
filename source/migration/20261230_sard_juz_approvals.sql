-- Additive migration: full-juz sard completion approvals
-- Supports teacher 1-tap approval with optional note and revoke,
-- visible to teacher, supervisor, admin, and linked guardian.

create table if not exists public.sard_juz_approvals (
    id uuid primary key default gen_random_uuid(),
    student_id uuid not null references public.students(id) on delete cascade,
    halaqa_id uuid references public.halaqas(id) on delete set null,
    juz smallint not null check (juz between 1 and 30),
    approved_on date not null default current_date,
    note text,
    approved_by uuid references auth.users(id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (student_id, juz)
);

create index if not exists idx_sard_juz_approvals_student_date
    on public.sard_juz_approvals (student_id, approved_on desc);

create index if not exists idx_sard_juz_approvals_halaqa_juz
    on public.sard_juz_approvals (halaqa_id, juz);

drop trigger if exists trg_sard_juz_approvals_updated_at on public.sard_juz_approvals;
create trigger trg_sard_juz_approvals_updated_at
    before update on public.sard_juz_approvals
    for each row execute function public.halaqati_set_updated_at();

alter table public.sard_juz_approvals enable row level security;

drop policy if exists sard_juz_approvals_select on public.sard_juz_approvals;
create policy sard_juz_approvals_select
    on public.sard_juz_approvals
    for select
    to authenticated
    using (
        public.can_access_student(student_id)
        or public.rc18_guardian_owns_student(student_id)
    );

drop policy if exists sard_juz_approvals_insert on public.sard_juz_approvals;
create policy sard_juz_approvals_insert
    on public.sard_juz_approvals
    for insert
    to authenticated
    with check (
        public.rc18_can_manage_student(student_id)
        and public.assoc_writable(coalesce(public.assoc_of_student(student_id), public.assoc_of_halaqa(halaqa_id)))
    );

drop policy if exists sard_juz_approvals_update on public.sard_juz_approvals;
create policy sard_juz_approvals_update
    on public.sard_juz_approvals
    for update
    to authenticated
    using (
        public.rc18_can_manage_student(student_id)
        and public.assoc_writable(coalesce(public.assoc_of_student(student_id), public.assoc_of_halaqa(halaqa_id)))
    )
    with check (
        public.rc18_can_manage_student(student_id)
        and public.assoc_writable(coalesce(public.assoc_of_student(student_id), public.assoc_of_halaqa(halaqa_id)))
    );

drop policy if exists sard_juz_approvals_delete on public.sard_juz_approvals;
create policy sard_juz_approvals_delete
    on public.sard_juz_approvals
    for delete
    to authenticated
    using (
        public.rc18_can_manage_student(student_id)
        and public.assoc_writable(coalesce(public.assoc_of_student(student_id), public.assoc_of_halaqa(halaqa_id)))
    );
