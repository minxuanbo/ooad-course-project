"""R23 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R23GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r23_request_limits_and_unknown_route(self):
        self.assertEqual(413, self.request('/auth/login', 'POST', raw=b'x' * 1048577)['status'])
        self.assertEqual(400, self.request('/auth/login', 'POST', raw=b'{broken')['status'])
        self.assertEqual(404, self.request('/api/users')['status'])


if __name__ == '__main__':
    unittest.main()
