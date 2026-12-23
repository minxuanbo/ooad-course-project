"""R20 校验部署来源、课程网关跨域预检和应用隔离。"""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))


if __package__:
    from .deployment_gateway_fixture import GatewayFixture
else:
    from deployment_gateway_fixture import GatewayFixture


class R20GatewayTest(GatewayFixture, unittest.TestCase):
    def test_tc_r20_other_application_cannot_use_course_gateway(self):
        self.identity['system'] = 'another-system'
        self.assertEqual(403, self.request('/auth/me')['status'])
        self.assertEqual(403, self.request('/auth/login', 'POST', raw=b'{"systems":["another-system"]}')['status'])

    def test_tc_r20_cors_is_exact_and_preflight_does_not_call_identity(self):
        self.assertEqual(403, self.request('/auth/me', origin='http://evil.test')['status'])
        self.assertEqual([], self.calls)
        result = self.request('/auth/me', 'OPTIONS', origin='http://course.test')
        self.assertEqual(204, result['status'])
        self.assertEqual('http://course.test', result['headers']['Access-Control-Allow-Origin'])
        self.assertEqual([], self.calls)


class R20PublicOriginTest(unittest.TestCase):
    """通过发布前的离线检查入口验证来源地址，不连接服务器。"""

    def test_tc_r20_public_origin_boundaries(self):
        """省略端口或指定 1 至 65535 均有效，非法端口必须在生成配置前拒绝。"""
        deploy = Path(__file__).resolve().parents[2] / 'deploy'
        template = (deploy / 'swarm.env.example').read_text(encoding='utf-8')
        rows = template.replace('CHANGE_ME', 'example').splitlines()
        with TemporaryDirectory() as directory:
            env = Path(directory) / 'swarm.env'
            for key, suffix, valid in (
                ('RBAC_PUBLIC_ORIGIN', '', True),
                ('COURSE_PUBLIC_ORIGIN', ':1', True),
                ('RBAC_PUBLIC_ORIGIN', ':65535', True),
                ('COURSE_PUBLIC_ORIGIN', ':0', False),
                ('RBAC_PUBLIC_ORIGIN', ':65536', False),
                ('COURSE_PUBLIC_ORIGIN', ':abc', False),
                ('RBAC_PUBLIC_ORIGIN', ':', False),
                ('COURSE_PUBLIC_ORIGIN', '/admin', False),
                ('COURSE_PUBLIC_ORIGIN', '?', False),
                ('RBAC_PUBLIC_ORIGIN', '#', False),
                ('RBAC_PUBLIC_ORIGIN', ' ', False),
            ):
                with self.subTest(key=key, suffix=suffix):
                    values = [line for line in rows if not line.startswith(key + '=')]
                    values.append(f'{key}=https://example.test{suffix}')
                    env.write_text('\n'.join(values), encoding='utf-8')
                    result = subprocess.run(
                        [sys.executable, str(deploy / 'check-config.py'), '--env', str(env)],
                        capture_output=True, text=True,
                    )
                    if valid:
                        self.assertEqual(0, result.returncode, result.stderr)
                    else:
                        self.assertNotEqual(0, result.returncode)
                        self.assertIn('PUBLIC_ORIGIN_REQUIRED:' + key, result.stderr)


if __name__ == '__main__':
    unittest.main()
