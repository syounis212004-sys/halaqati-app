"""Architecture smoke checks: use with the Room device and JVM behavior tests."""
from pathlib import Path
import unittest
root = Path(__file__).resolve().parents[1]
code = (root / 'app/src/main/java/com/mohammedsamir/halaqati/data/HalaqatiRepository.kt').read_text()
def between(a, b):
    return code.split(a, 1)[1].split(b, 1)[0]
class AuthorizationCacheTest(unittest.TestCase):
    def test_overview_stored_only_after_validation_transaction(self):
        block = between('fun contestV2Overview(contest:', 'fun contestV2CopyRejected(')
        self.assertNotIn('deletePrefixExact', block.split('val response = try', 1)[0])
        self.assertLess(block.index('getJSONArray("rows")'), block.rindex('offlineDb.runInTransaction'))
        self.assertIn('contestV2AllowsStaleRead(e)', block)
        self.assertIn('contestV2OverviewCached(contest, offset, owner)', block)
    def test_permission_failure_purges_reads_but_not_outbox(self):
        block = between('private fun purgeContestV2Scope(', 'fun contestV2Available(')
        self.assertIn('contest-v2-overview:', block)
        self.assertIn('contest-v2:list', block)
        self.assertNotIn('offlineDb.outbox()', block)
    def test_daily_keeps_server_directed_purge(self):
        block = between('fun contestV2Daily(', 'fun contestV2QueueRecord(')
        self.assertIn('response.optBoolean("fallback_required")', block)
        self.assertIn('contestV2RevokesCachedReads(e)', block)
        self.assertIn('purgeContestV2Day(owner, dataset)', block)
if __name__ == '__main__':
    unittest.main()
