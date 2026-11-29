"""R19 验证当前接入配置可生成完整、真实的空库夹具，不连接数据库。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from course_integration_fixture import course_catalog, rbac_sql


class R19CourseIntegrationFixtureTest(unittest.TestCase):
    def test_tc_r19_formatted_source_preserves_catalog(self):
        """直接读取当前登记目录，保留多路由短码并包含新增组织查询。"""
        display, routes = course_catalog()
        self.assertEqual(17, len(display))
        self.assertEqual(18, len(routes))
        self.assertEqual(25, sum(map(len, routes.values())))
        self.assertEqual(23, len({route for entries in routes.values() for route in entries}))
        for code in ('TCM', 'CV', 'CTM', 'TEC'):
            self.assertEqual({'CV': 3, 'CTM': 4}.get(code, 2), len(routes[code]), code)


if __name__ == '__main__':
    unittest.main()
