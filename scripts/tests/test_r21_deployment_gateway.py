"""R21 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R21GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r21_other_application_cannot_use_course_gateway(self):
        self.identity['system'] = 'another-system'
        self.assertEqual(403, self.request('/auth/me')['status'])
        self.assertEqual(403, self.request('/auth/login', 'POST', raw=b'{"systems":["another-system"]}')['status'])

    def test_tc_r21_cors_is_exact_and_preflight_does_not_call_identity(self):
        self.assertEqual(403, self.request('/auth/me', origin='http://evil.test')['status'])
        self.assertEqual([], self.calls)
        result = self.request('/auth/me', 'OPTIONS', origin='http://course.test')
        self.assertEqual(204, result['status'])
        self.assertEqual('http://course.test', result['headers']['Access-Control-Allow-Origin'])
        self.assertEqual([], self.calls)


if __name__ == '__main__':
    unittest.main()
