#!/usr/bin/env python3
"""Static contract gate paired with real SQL and JUnit/emulator tests."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
base = root / "app/src/main/java/com/mohammedsamir/halaqati"
repo = (base / "data/HalaqatiRepository.kt").read_text()
policy = (base / "data/AccountAccessPolicy.kt").read_text()
api = (base / "data/SupabaseApi.kt").read_text()
parity = (base / "ui/screens/GuardianParityScreens.kt").read_text()

def part(text, start, end):
    a = text.index(start)
    b = text.index(end, a + len(start))
    assert a < b
    return text[a:b]

whitelist = part(policy, "fun allowsPendingGuardianLinkRpc(", "fun temporaryGuardianReadFailure(")
assert 'name == "rc_request_guardian_link"' in whitelist
for requirement in (
    "known.id == owner", "owner != null", "known != null", "known.role == UserRole.GUARDIAN",
    "known.requestedRole == UserRole.GUARDIAN", 'known.approvalStatus == "pending"', "!known.frozen",
):
    assert requirement in whitelist, requirement
assert 'profile.active && profile.approvalStatus == "approved" && !frozen(profile)' in policy
assert '!allowsOperational(known)' in policy
rpc = part(repo, "private fun rpcObject(", "private fun friendlyRpcError(")
assert 'name == "rc_complete_signup"' in rpc
assert "!signingOut && AccountAccessPolicy.allowsPendingGuardianLinkRpc(name, sessionAccountId(), _observedProfile.value)" in rpc
assert "withAuthRetry(allowRestricted = allowRestricted)" in rpc
link = part(repo, "fun requestGuardianLink(", "fun mySignupStatusText(")
assert "api.withExpectedAccount(owner)" in link
assert "!signingOut && isCurrentSession(owner)" in link
assert '"rc_request_guardian_link"' in link
assert "p_national_id" in link and "p_birth_date" in link
assert "association_id" not in link
assert "checkedSession()" in part(api, "private fun call(", "/** Every successful sign-in")
assert "requestScope.requireOwner(it?.userId)" in api

children = part(repo, "fun guardianChildren(", "private fun guardianOwnsCachedChild(")
assert "requireFresh || error !is SupabaseException || !missingProjection(error)" in children
assert "guardianReadAccessDenied(error)" in children
assert "purgeGuardianChildCaches" in children
assert "CACHE_GUARDIAN_CHILDREN" in children
assert "temporaryGuardianReadFailure(error)" in children
guard = part(repo, "private fun requireFreshGuardianFallback(", "private fun ownGuardianCompetitionRows(")
assert "guardianReadAccessDenied(error)" in guard and "throw error" in guard
assert "guardianChildren(forceRefresh = true, requireFresh = true).any { it.id == studentId }" in guard
for start, end in (
    ("fun guardianDashboard(", "/** Guardian membership lists"),
    ("fun guardianChildOverview(", "/**\n     * RC38"),
    ("fun guardianCompetition(", "/** RC18: immutable month archive"),
    ("fun studentPlanMonthHistoryResult(", "// Preserve the existing caller contract"),
    ("fun studentAchievementBadges(", "/** RC19: verified monthly"),
):
    body = part(repo, start, end)
    assert "requireFreshGuardianFallback" in body, start
    assert "if (!online())" in body, start
assert 'row.optString("student_id") == studentId && row.optBoolean("is_my_child")' in repo
assert parity.count("forceRefresh = online || force, requireFresh = online") == 2
print("GUARDIAN_ANDROID_SOURCE_CONTRACT_PASS")
