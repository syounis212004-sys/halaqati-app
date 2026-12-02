from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/"app/src/main/java/com/mohammedsamir/halaqati/ui"
repo=(ui.parent/"data/HalaqatiRepository.kt").read_text()
screen=(ui/"screens/AwardsV2Screen.kt").read_text()
sql=(root/"migration/proposals/monthly_awards_v2_policy.sql").read_text()
runs=(root/"migration/proposals/monthly_awards_v2_preview.sql").read_text()
wf=(root.parent/".github/workflows/halaqati-v29129-validation.yml").read_text()
for endpoint in ("rc_award_policy_v2","rc_save_award_policy_v2","rc_awards_v2_context","rc_awards_v2_snapshot","rc_awards_v2_compute","rc_awards_v2_review"):
    assert endpoint in repo and endpoint in sql+runs
assert "weights must sum to 100" in sql and "x<minimum" in sql
assert "cardinality(missing)=0" in sql
assert "legacy approved month preserved" in runs and "approved scope requires explicit reopen reason" in runs
assert "scope_role" in runs and "student_guardians" in runs and "donor_halaqas" in runs
assert "phone" not in runs
assert "cache.get(owner, key, null)" in repo and 'cache.invalidate(owner, "award-v2:")' in repo
assert "snapshot = null" in screen and "awardV2Policy" in screen and "saveAwardV2Policy" in screen
assert "NativeReportExport.exportXlsx" in screen and "AwardsV2Export.pdf" in screen
assert "awards-v2-sql:" in wf and "manual-finish-sql, awards-v2-sql]" in wf
assert "cancel-in-progress: false" in wf
print("Awards v2 source wiring checked; SQL fixtures and Android execution are separate gates")

ops=(root/"migration/proposals/monthly_awards_v2_operations.sql").read_text()
legacy=(root/"migration/proposals/monthly_awards_v2_legacy_privacy.sql").read_text()
opsui=(ui/"screens/AwardsV2Operations.kt").read_text()
for endpoint in ("rc_awards_v2_month_review","rc_awards_v2_notifications","rc_awards_v2_inbox","rc_awards_v2_contact_options","rc_awards_v2_contact_consent","rc_awards_v2_contact_read","rc_awards_v2_global","rc_awards_v2_map_category","rc_awards_v2_category_maps"):
    assert endpoint in repo and endpoint in ops
assert "phone_snapshot" in ops and "p.phone=c.phone_snapshot" in ops
assert "contact_allowed',false,'phone',null" in legacy
assert "reviewed scopes changed; reload" in ops and "local policies differ from global policy" in ops
assert "AwardOperationsPanel" in screen and "AwardContactPanel" in screen
assert "awardV2Online(\"rc_awards_v2_contact_read\"" in repo
assert "monthly_awards_v2_operations.sql" in wf
print("Award operations and legacy privacy source wiring verified")

import re
assert not re.search(r'(?<!\$)\$(?!\$)',ops), "broken SQL dollar quote"
assert len((root.parent/"docs/PROJECT_MEMORY.md").read_text().splitlines())<100, "project memory line cap"

lines=(root/"migration/proposals/monthly_awards_v2_line_evidence.sql").read_text()
assert "distinct on (x.key)" in lines and "qcf_line_keys" in lines and "exists(select 1 from invalid)" in lines
assert "monthly_awards_v2_line_evidence.sql" in wf
# Match body delimiters only; regex end anchors inside SQL string literals are legal.
assert not re.search(r"\bas \$(?!\$)|\bend \$(?!\$);",lines,re.I)

scheduler=(root/"migration/proposals/monthly_awards_v2_scheduler.sql").read_text()
cert=(root/"migration/proposals/monthly_awards_v2_certificates.sql").read_text()
assert "improvement_metrics" in runs and "p.policy=c.policy" in runs
assert "compute_core" in runs and "compute_previous_month" in scheduler
assert "rc_awards_v2_scheduler" in repo and "rc_awards_v2_scheduler" in scheduler
assert "rc_awards_v2_issue_certificate" in repo and "rc_awards_v2_issue_certificate" in cert
assert "primary key(month,halaqa_id,track,student_id)" in cert and "rc24_issue_certificate" in cert
assert "NativeCertificate.draftFromRevision" in screen and "issueCertificates" in screen
assert "monthly_awards_v2_scheduler.sql" in wf and "monthly_awards_v2_certificates.sql" in wf
print("Improvement, scheduler and certificate source wiring verified")

assert 'return if (action == "read") JSONObject(awardV2Read("rc_awards_v2_global", args)) else awardV2Write' in repo
assert "baseline_policy" in runs and "improvement baselines differ across circles" in ops
assert "reopen reason required" in ops and "reopen_reason" in ops
assert "deferrable initially deferred" in cert and "rc121_certificate_scope_guard" in cert and "no matching program membership" in cert
print("Certificate scope, global comparability and typed RPC source checks verified")

range_sql=(root/"migration/proposals/monthly_awards_v2_range.sql").read_text()
freeze=(root/"migration/proposals/monthly_awards_v2_tathbit_freeze_range.sql").read_text()
engine=(ui.parent/"plans/SmartPlanEngine.kt").read_text()
assert "tathbitSpanCompletion" in engine and "current == terminal" in engine
assert "range_keys" in range_sql and "route_position" in range_sql and "frontier=terminal_pos" in range_sql
assert "covered_lines" in freeze and "sum(e.pages_count)" not in freeze
assert "generate-awards-qcf-sql.py" in wf and "monthly_awards_v2_range.sql" in wf
print("User-approved range progress source wiring verified")
