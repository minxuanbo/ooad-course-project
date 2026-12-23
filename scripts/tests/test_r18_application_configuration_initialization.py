"""R18 核验首次接入使用的权限与路由配置。"""
import json
from pathlib import Path
import unittest


class R18ApplicationConfigurationInitializationTest(unittest.TestCase):
    def test_tc_r18_course_authorities_have_real_api_mappings(self):
        """每个课程 API 短码均须对应有效路由，登录项不能绑定接口。"""
        root = Path(__file__).resolve().parents[2] / 'integrations/course'
        catalog = json.loads((root / 'catalog.json').read_text(encoding='utf-8'))
        configuration = json.loads((root / 'initialization.json').read_text(encoding='utf-8'))
        self.assertNotIn(configuration['admissionPermission'], catalog['routes'])
        self.assertEqual(17, len(set(catalog['authorities'])))
        for code in catalog['authorities']:
            with self.subTest(code=code):
                routes = catalog['routes'][code]
                self.assertTrue(routes)
                self.assertEqual(len(routes), len(set(map(tuple, routes))))
                for method, path in routes:
                    self.assertIn(method, {'GET', 'POST', 'PUT', 'PATCH', 'DELETE'})
                    self.assertTrue(path.startswith('/'))
