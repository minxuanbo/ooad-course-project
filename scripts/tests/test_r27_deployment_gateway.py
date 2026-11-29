"""R27 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from concurrent.futures import ThreadPoolExecutor
import os
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from integrations.course.deployment_store import AuditConflict, MysqlAuditStore


if __package__:
    from .deployment_gateway_fixture import MysqlAuditFixture
else:
    from deployment_gateway_fixture import MysqlAuditFixture


@unittest.skipUnless(os.environ.get('DEPLOY_TEST_DB_FILE'), '需要本轮隔离MySQL配置')
class R27MysqlAuditTest(MysqlAuditFixture, unittest.TestCase):
    def test_tc_r27_concurrent_idempotency_and_restart(self):
        with ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda _: self.store.write(self.system, self.actor, self.body), range(4)))
        self.assertTrue(all(result == results[0] for result in results))
        restarted = MysqlAuditStore(self.connect, self.connect)
        result = restarted.query(self.system, {})
        self.assertEqual(1, result['total'])
        self.assertEqual(results[0], result['items'][0])
        self.assertEqual(0, restarted.query('other-' + self.system, {})['total'])
        with self.assertRaises(AuditConflict):
            restarted.write(self.system, self.actor, dict(self.body, target='不同重放'))
        with self.assertRaises(AuditConflict):
            restarted.write(self.system, dict(self.actor, id=9), self.body)


if __name__ == '__main__':
    unittest.main()
