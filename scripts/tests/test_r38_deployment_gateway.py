"""R38 独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R38GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r38_health_uses_operational_probe_without_anonymous_identity_requests(self):
        """存活探测只读运维健康状态，不制造未识别主体的鉴权失败。"""
        class Store:
            """只记录健康调用，业务审计接口不参与本测试。"""
            def ping(self):
                return None
        self.app.store = Store()
        probes = []
        def health():
            probes.append(True)
            return 200, {'status': 'UP'}
        self.app.health_probe = health
        for _ in range(3):
            self.assertEqual(200, self.request('/healthz', token=None)['status'])
        self.assertEqual(3, len(probes))
        self.assertEqual([], self.calls)
        self.app.health_probe = lambda: (503, {'status': 'DOWN'})
        self.assertEqual(503, self.request('/healthz', token=None)['status'])
        self.app.health_probe = lambda: (200, {'status': 'DOWN'})
        self.assertEqual(503, self.request('/healthz', token=None)['status'])


if __name__ == '__main__':
    unittest.main()
