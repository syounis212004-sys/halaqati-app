#!/usr/bin/env bash
# Run only against a fresh disposable PostgreSQL 17 database in CI:
# createdb halaqati_plan_lifecycle_fixture && bash source/scripts/test-fixed-plan-lifecycle.sh
# Standard PGHOST/PGPORT/PGUSER may point to the disposable CI container.
set -euo pipefail
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
db=halaqati_plan_lifecycle_fixture
psql=(psql -X -v ON_ERROR_STOP=1 --dbname "$db")
test "$("${psql[@]}" -Atc "SELECT count(*) FROM pg_tables WHERE schemaname NOT IN ('pg_catalog','information_schema')")" = 0 || {
  echo "Refusing non-empty fixture database" >&2; exit 1;
}
defs="$repo/docs/audits/stability-p0-r2-20261206/live-definitions"
health="$repo/source/migration/20261002_v2550_rc19_smart_plan_control_center.sql"
"${psql[@]}" -f "$repo/source/migration/tests/fixed_plan_lifecycle_fixture.sql"
for name in rc152_roll_tathbit_months_core rc182_start_month rc19_start_month_pre_rc191 rc191_isolate_cross_month_phases rc19_start_month; do
  (cat "$defs/$name.sql.txt"; printf ';\n') | "${psql[@]}"
done
sed -n '/^create or replace function public.rc19_record_plan_health(/,/^-- 2) Verified/p' "$health" | "${psql[@]}"
archive_baseline="$repo/source/migration/20261002_v2542_rc18_2_session_monthly_continuity.sql"
sed -n '/^create or replace function public.rc18_archive_finished_plans(/,/^-- ---------------------------------------------------------------------------/p' "$archive_baseline" | "${psql[@]}"
migration="$repo/source/migration/20261217113000_fixed_plan_lifecycle.sql"
archive_migration="$repo/source/migration/20261217113200_fixed_plan_month_archives.sql"
"${psql[@]}" -f "$migration" -f "$migration" -f "$archive_migration" -f "$archive_migration" \
  -f "$repo/source/migration/tests/fixed_plan_lifecycle_test.sql" -f "$repo/source/migration/tests/fixed_plan_month_archives_test.sql"
