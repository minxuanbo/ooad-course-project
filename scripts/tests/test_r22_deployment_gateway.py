"""R22 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R22GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r22_partial_mapping_closes_whole_shortcode_then_recovers_without_cache(self):
        """同一令牌每次都重新检查配置所需路由全集。"""
        self.assertFalse(self.request('/auth/permissions/TCM')['body']['allowed'])
        self.identity['permissionApis']['TCM'].append({'method': 'DELETE', 'path': '/current-term'})
        self.assertTrue(self.request('/auth/permissions/TCM')['body']['allowed'])
        self.identity['permissions'].remove('TCM')
        self.assertFalse(self.request('/auth/permissions/TCM')['body']['allowed'])


if __name__ == '__main__':
    unittest.main()
