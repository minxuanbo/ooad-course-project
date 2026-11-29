"""R29 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
import os
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import MysqlAuditFixture
else:
    from deployment_gateway_fixture import MysqlAuditFixture


@unittest.skipUnless(os.environ.get('DEPLOY_TEST_DB_FILE'), '需要本轮隔离MySQL配置')
class R29MysqlAuditTest(MysqlAuditFixture, unittest.TestCase):
    def test_tc_r29_database_filter_and_pagination(self):
        self.store.write(self.system, self.actor, self.body)
        self.store.write(self.system, self.actor, dict(self.body, requestId='second', target='删除课程'))
        result = self.store.query(self.system, {'target': ['修改'], 'actorId': ['8'], 'pageSize': ['1']})
        self.assertEqual(1, result['total'])
        self.assertEqual('修改课程', result['items'][0]['target'])
        self.assertEqual([], self.store.query(self.system, {'page': ['3'], 'pageSize': ['1']})['items'])
        with self.assertRaises(ValueError):
            self.store.query(self.system, {'from': ['2026-01-01']})


if __name__ == '__main__':
    unittest.main()
