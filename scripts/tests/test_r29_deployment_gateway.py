"""R29 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R29GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r29_codes_require_complete_routes_and_valid_upstream(self):
        """集合与单项均拒绝残缺的短码，依赖失败不伪装为空授权。"""
        path = '/auth/api-permissions'
        self.app.catalog['authorities'] = ['TCM']
        original = self.app.upstream
        payload = {'operationIds': ['TCM', 'TCM', 'LOGIN', 'createTerm']}

        def upstream(url, *args, **kwargs):
            if url == path:
                return 200, payload
            if url == path + '/TCM':
                return 200, {'operationId': 'TCM', 'allowed': True}
            return original(url, *args, **kwargs)

        self.app.upstream = upstream
        self.assertEqual({'operationIds': []}, self.request(path)['body'])
        self.assertFalse(self.request(path + '/TCM')['body']['allowed'])
        self.identity['permissionApis']['TCM'].append({'method': 'DELETE', 'path': '/current-term'})
        self.assertEqual({'operationIds': ['TCM']}, self.request(path)['body'])
        self.assertTrue(self.request(path + '/TCM')['body']['allowed'])
        self.assertEqual(404, self.request(path + '/')['status'])
        self.assertEqual(404, self.request(path, 'POST')['status'])
        self.assertEqual(404, self.request(path + '/createTerm')['status'])
        self.assertEqual(404, self.request(path + '/IDR')['status'])
        payload['operationIds'] = None
        self.assertEqual(503, self.request(path)['status'])
        self.failure = True
        self.assertEqual(503, self.request(path)['status'])

    def test_tc_r29_request_limits_and_unknown_route(self):
        self.assertEqual(413, self.request('/auth/login', 'POST', raw=b'x' * 1048577)['status'])
        self.assertEqual(400, self.request('/auth/login', 'POST', raw=b'{broken')['status'])
        self.assertEqual(404, self.request('/api/users')['status'])


if __name__ == '__main__':
    unittest.main()
