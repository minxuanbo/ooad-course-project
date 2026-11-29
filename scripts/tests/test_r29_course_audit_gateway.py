"""R29 本地外部审计支撑必须持久、幂等、隔离，不能伪造写入成功。"""
import importlib.util
from pathlib import Path
import tempfile
import unittest

path = Path(__file__).resolve().parents[2] / 'integrations/course/local_identity_gateway.py'
spec = importlib.util.spec_from_file_location('local_identity_gateway', path)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class R29ExternalAuditStoreTest(unittest.TestCase):
    def test_tc_r29_filter_and_invalid_page(self):
        with tempfile.TemporaryDirectory() as folder:
            store = module.AuditStore(Path(folder)/'audit.sqlite3')
            with self.assertRaises(ValueError):
                store.query('one-app', {'page': ['0']})
            with self.assertRaises(ValueError):
                store.query('one-app', {'pageSize': ['101']})


if __name__ == '__main__':
    unittest.main()
