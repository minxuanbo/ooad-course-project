"""R31 验证联调探针失败后不会把临时课程授权留给夹具账号。"""
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from verify_course_integration import Verification, main


class R31CourseIntegrationCleanupTest(unittest.TestCase):
    """通过内存服务状态注入UL故障，不连接真实后端或数据库。"""

    def test_tc_r31_lookup_failure_restores_original_role(self):
        """查询链失败也必须恢复角色完整集合，避免多留一个UL权限。"""
        state = {'ids': [2]}
        verification = Verification('http://127.0.0.1:8081', 'http://127.0.0.1:8080', 'synthetic')

        def request(label, base, path, expected, method='GET', token=None, body=None):
            """只模拟角色持久状态；使用真实临时授权上下文验证失败恢复。"""
            if method == 'PUT':
                state['ids'] = list(body['ids'])
            return {'data': {'ids': list(state['ids'])}}

        with patch.object(verification, 'request', side_effect=request):
            with self.assertRaisesRegex(AssertionError, '模拟UL查询失败'):
                with verification.temporary_permissions('synthetic'):
                    verification.request('变更', verification.rbac, '/api/roles/51/permissions',
                                         200, 'PUT', 'synthetic', {'ids': [1,2]})
                    raise AssertionError('模拟UL查询失败')
        self.assertEqual([2], state['ids'])

    def test_tc_r31_gateway_uses_configured_loopback_origin(self):
        """完整联调使用指定的本机网关，拒绝远端、内嵌凭据和非源地址。"""
        private = Path(__file__).resolve().parents[2] / '.local'
        private.mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(dir=private) as directory, \
                patch.dict(os.environ, {'UI_FIXTURE_PASSWORD': 'synthetic'}), \
                patch.object(Verification, 'run') as run, redirect_stderr(StringIO()), redirect_stdout(StringIO()):
            arguments = ['probe', '--fixture', '--report', str(Path(directory) / 'probe.json'), '--gateway']
            with patch.object(sys, 'argv', arguments + ['http://127.0.0.1:19851/']):
                main()
            run.assert_called_once_with('http://127.0.0.1:19851')
            for invalid in ('https://example.org', 'http://user@localhost:8085', 'http://localhost/path'):
                with self.subTest(invalid=invalid), patch.object(sys, 'argv', arguments + [invalid]), \
                        self.assertRaises(SystemExit):
                    main()
            run.assert_called_once()


if __name__ == '__main__':
    unittest.main()
