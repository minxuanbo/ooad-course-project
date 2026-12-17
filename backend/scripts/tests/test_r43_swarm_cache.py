"""TC-R43 校验 Swarm 中两端的 Redis 配置和独立策略选择，不连接集群。"""

from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

import yaml


ROOT = Path(__file__).resolve().parents[3]
DEPLOY = ROOT / 'deploy'


class R43SwarmCacheTest(unittest.TestCase):
    """通过实际命令读取模板并核对渲染的服务配置。"""

    def render(self, **overrides):
        """临时配置只包含虚构镜像名和非秘密设置。"""
        template = (DEPLOY / 'swarm.env.example').read_text(encoding='utf-8')
        rows = [line for line in template.splitlines() if line.partition('=')[0] not in overrides]
        rows.extend(f'{name}={value}' for name, value in overrides.items())
        local = ROOT / '.local'
        local.mkdir(exist_ok=True)
        with TemporaryDirectory(dir=local) as directory:
            env = Path(directory) / 'swarm.env'
            stack = Path(directory) / 'stack.yml'
            env.write_text('\n'.join(rows).replace('CHANGE_ME', 'example'), encoding='utf-8')
            result = subprocess.run(
                [sys.executable, str(DEPLOY / 'check-config.py'), '--env', str(env),
                 '--output', str(stack)], capture_output=True, text=True,
            )
            if result.returncode:
                self.assertFalse(stack.exists())
                return result.stderr
            return yaml.safe_load(stack.read_text(encoding='utf-8'))['services']

    def test_r43_independent_cache_and_strategy(self):
        """各套策略和课程端独立选用内网 Redis，使用不同的认证文件。"""
        for strategy in ('structured', 'ddd', 'functional', 'fullpower'):
            with self.subTest(strategy=strategy):
                services = self.render(RBAC_BACKEND_STRATEGY=strategy, COURSE_BACKEND_STRATEGY='fullpower',
                                       REDIS_HOST='rbac-cache', COURSE_REDIS_HOST='course-cache',
                                       REDIS_PORT='6380', COURSE_REDIS_PORT='6381',
                                       APP_CACHE_ENABLED='true')
                self.assertIsInstance(services, dict)
                for name, expected, host in (('rbac', strategy, 'rbac-cache'),
                                             ('course', 'fullpower', 'course-cache')):
                    backend = services[name + '-backend']
                    env = backend['environment']
                    self.assertEqual(expected, env['APP_BACKEND_STRATEGY'])
                    self.assertEqual(host, env['REDIS_HOST'])
                    self.assertEqual('6380' if name == 'rbac' else '6381', env['REDIS_PORT'])
                    self.assertNotIn('REDIS_PASSWORD', env)
                    secrets = {s['target']: s['source'] for s in backend['secrets']}
                    self.assertEqual(name + '_redis_password', secrets['spring.data.redis.password'])
                self.assertEqual('true', services['rbac-backend']['environment']['APP_CACHE_ENABLED'])

    def test_r43_invalid_cache_settings(self):
        """非法策略、地址、端口和过期时间必须在渲染前拒绝。"""
        for key, value in (('COURSE_BACKEND_STRATEGY', 'functional'), ('RBAC_BACKEND_STRATEGY', 'mixed'),
                           ('REDIS_HOST', '127.0.0.1'), ('COURSE_REDIS_PORT', '65536'),
                           ('REDIS_HOST', 'bad..name'), ('REDIS_HOST', '8.8.8.8'),
                           ('APP_CACHE_TTL_SECONDS', '9223372036854775808'),
                           ('REDIS_PORT', '0'), ('APP_CACHE_ENABLED', 'yes'),
                           ('APP_CACHE_TTL_SECONDS', '0'), ('APP_CACHE_NAMESPACE', 'bad*')):
            with self.subTest(key=key):
                result = self.render(**{key: value})
                self.assertIsInstance(result, str)
                self.assertIn('INVALID_' + key, result)

    def test_r43_rejects_shared_endpoint(self):
        """大小写及 DNS 尾点不应掩盖同一实例。"""
        self.assertIn('SHARED_REDIS_ENDPOINT', self.render(REDIS_HOST='COURSE-REDIS.'))
        services = self.render(REDIS_HOST='course-redis', REDIS_PORT='6380')
        self.assertIsInstance(services, dict)
