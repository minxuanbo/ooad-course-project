"""R25 验证当前接入配置可生成完整、真实的空库夹具，不连接数据库。"""
import os
import re
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from course_integration_fixture import rbac_sql


class R25CourseIntegrationFixtureTest(unittest.TestCase):
    def test_tc_r25_generated_sql_keeps_two_systems_and_explicit_admission(self):
        """实际生成的SQL包含课程API和显式教师角色，不扩散至全部员工。"""
        with patch.dict(os.environ, {'UI_FIXTURE_PASSWORD': 'R29-synthetic-fixture-only'}):
            sql = rbac_sql()
        self.assertIn("'course-project-management'", sql)
        self.assertIn("'GET','/auth/users/{userId}'", sql)
        self.assertNotIn('/identity/users/', sql)
        self.assertIn('INSERT INTO user_roles VALUES(5,50),(6,50),(8,50),(8,51),(9,52),(10,52);', sql)
        apis = re.findall(r"INSERT INTO api_resources VALUES\(\d+,2,'([^']+)','([^']+)'", sql)
        self.assertEqual(23, len(apis))
        self.assertEqual(23, len(set(apis)))


if __name__ == '__main__':
    unittest.main()
