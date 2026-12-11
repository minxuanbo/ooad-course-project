"""R24 验证当前接入配置可生成完整、真实的空库夹具，不连接数据库。"""
import os
import re
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from personnel_protection import PersonnelProtection
from course_integration_fixture import course_catalog, rbac_sql


class R24CourseIntegrationFixtureTest(unittest.TestCase):
    def test_tc_r24_current_fixture_includes_both_directory_permissions(self):
        """新增目录API须进入当前空库夹具，普通教师与学生不获得目录管理权。"""
        _, routes = course_catalog()
        self.assertEqual([('GET', '/auth/departments')], routes['IDR'])
        self.assertEqual([('GET', '/auth/departments/{departmentId}/users')], routes['IDU'])
        with patch.dict(os.environ, {'UI_FIXTURE_PASSWORD': 'R33-synthetic-fixture-only'}):
            sql = rbac_sql(protection=PersonnelProtection('fixture', bytes(32), bytes([1])*32))
        self.assertIn("'/auth/departments'", sql)
        self.assertIn("'/auth/departments/{departmentId}/users'", sql)
        for code in ('IDR', 'IDU'):
            permission = re.search(r"INSERT INTO permissions VALUES\((\d+),2,NULL,'" + code + "'", sql).group(1)
            for role in (1, 51):
                self.assertIn(f'INSERT INTO role_permissions VALUES({role},{permission});', sql)
            for role in (50, 52):
                self.assertNotIn(f'INSERT INTO role_permissions VALUES({role},{permission});', sql)


if __name__ == '__main__':
    unittest.main()
