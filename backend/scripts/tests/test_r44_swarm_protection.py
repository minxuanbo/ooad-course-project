"""验证全新 Swarm 发布的非秘密配置和两把独立的保护密钥。"""

import base64
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest


ROOT = Path(__file__).resolve().parents[3]
DEPLOY = ROOT / 'deploy'


class R44SwarmProtectionTest(unittest.TestCase):
    """从发布文档使用的脚本入口核对 R44 所需配置。"""

    def test_r44_creates_independent_protection_secrets(self):
        """首次部署生成可直接导入的密钥，不把值打印到日志。"""
        local = ROOT / '.local'
        local.mkdir(exist_ok=True)
        with TemporaryDirectory(dir=local) as directory:
            secrets = Path(directory) / 'secrets'
            result = subprocess.run(
                [sys.executable, str(DEPLOY / 'create-secrets.py'), '--directory', str(secrets)],
                check=True, capture_output=True, text=True,
            )
            names = ('rbac_protection_aes_key', 'rbac_protection_hmac_key')
            self.assertTrue(set(names).issubset(path.name for path in secrets.iterdir()))
            encoded = [(secrets / name).read_text(encoding='utf-8') for name in names]
            keys = [base64.b64decode(value, validate=True) for value in encoded]
            self.assertEqual([32, 32], [len(key) for key in keys])
            self.assertNotEqual(*keys)
            for value in encoded:
                self.assertNotIn(value, result.stdout)

    def test_r44_renders_version_and_rejects_missing_or_invalid_version(self):
        """校验器接受完整配置，缺失保护版本时在部署前退出。"""
        text = (DEPLOY / 'swarm.env.example').read_text(encoding='utf-8').replace('CHANGE_ME', 'example')
        local = ROOT / '.local'
        local.mkdir(exist_ok=True)
        with TemporaryDirectory(dir=local) as directory:
            env = Path(directory) / 'swarm.env'
            rendered = Path(directory) / 'stack.yml'
            env.write_text(text, encoding='utf-8')
            command = [sys.executable, str(DEPLOY / 'check-config.py'), '--env', str(env)]
            valid = subprocess.run(
                command + ['--output', str(rendered)], capture_output=True, text=True,
            )
            self.assertEqual(0, valid.returncode, valid.stderr)
            output = rendered.read_text(encoding='utf-8')
            self.assertNotIn('${RBAC_PROTECTION_VERSION', output)
            self.assertIn('"v1"', next(line for line in output.splitlines()
                                      if 'RBAC_PROTECTION_VERSION:' in line))
            for value in ('', 'RBAC_PROTECTION_VERSION=contains space'):
                lines = [line for line in text.splitlines()
                         if not line.startswith('RBAC_PROTECTION_VERSION=')]
                env.write_text('\n'.join(lines + [value]), encoding='utf-8')
                invalid = subprocess.run(command, capture_output=True, text=True)
                self.assertNotEqual(0, invalid.returncode)
                self.assertIn('INVALID_RBAC_PROTECTION_VERSION', invalid.stderr)
