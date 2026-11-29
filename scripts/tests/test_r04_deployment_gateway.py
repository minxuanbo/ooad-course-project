"""R04 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R04GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r04_logout_preserves_upstream_204_even_after_session_expires(self):
        """退出保持原协议的幂等及空体，不能被网关改成401。"""
        self.identity = {'code': 'TOKEN_EXPIRED'}
        def upstream(path, method='GET', token=None, body=None):
            return (204, None) if path == '/auth/logout' else (401, self.identity)
        self.app.upstream = upstream
        result = self.request('/auth/logout', 'POST')
        self.assertEqual(204, result['status'])
        self.assertEqual(b'', result['raw'])


if __name__ == '__main__':
    unittest.main()
