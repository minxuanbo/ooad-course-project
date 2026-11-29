"""R27 本地外部审计支撑必须持久、幂等、隔离，不能伪造写入成功。"""
import importlib.util
from pathlib import Path
import tempfile
import io
import unittest

path = Path(__file__).resolve().parents[2] / 'integrations/course/local_identity_gateway.py'
spec = importlib.util.spec_from_file_location('local_identity_gateway', path)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class R27ExternalAuditStoreTest(unittest.TestCase):
    def test_tc_r27_persistent_idempotent_and_isolated(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/'audit.sqlite3'
            store = module.AuditStore(path)
            actor = {'id': 5, 'name': '虚构用户', 'roles': ['teacher'], 'deleted': False}
            body = {'requestId': 'one', 'type': 'roster_changed', 'objectType': 'class',
                    'objectId': 'cpm-class-1', 'target': '添加学生', 'before': {}, 'after': {'state': 'enrolled'}}
            first = store.write('one-app', actor, body, {'classId': 'cpm-class-1'})
            self.assertIsInstance(first, dict)
            self.assertEqual(first, store.write('one-app', actor, body, {'classId': 'cpm-class-1'}))
            restarted = module.AuditStore(path)
            result = restarted.query('one-app', {'page': ['1'], 'pageSize': ['20']})
            self.assertEqual(1, result['total'])
            self.assertEqual(first, result['items'][0])
            self.assertEqual(0, restarted.query('other-app', {})['total'])
            changed = dict(body, target='伪造重放')
            with self.assertRaises(ValueError):
                store.write('one-app', actor, changed)


class R27ChunkedProtocolTest(unittest.TestCase):

    """老师真实Spring客户端使用分块发送JSON，不能把合法请求误当成空体。"""

    def test_tc_r27_chunked_body_matches_content_length(self):
        body = b'{"systems":["course-project-management"]}'
        chunk = format(len(body), 'x').encode()+b'\r\n'+body+b'\r\n0\r\n\r\n'
        self.assertEqual(body, module.request_bytes({'Transfer-Encoding': 'chunked'}, io.BytesIO(chunk)))
        self.assertEqual(body, module.request_bytes({'Content-Length': str(len(body))}, io.BytesIO(body)))
        with self.assertRaises(ValueError):
            module.request_bytes({'Transfer-Encoding': 'chunked'}, io.BytesIO(b'100001\r\n'))


if __name__ == '__main__':
    unittest.main()
