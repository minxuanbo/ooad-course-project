"""R32 验证当前接入配置可生成完整、真实的空库夹具，不连接数据库。"""
import os
import re
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from personnel_protection import PersonnelProtection
from course_integration_fixture import rbac_sql, teacher_sql


class R32CourseIntegrationFixtureTest(unittest.TestCase):
    def test_tc_r32_generated_sql_keeps_two_systems_and_explicit_admission(self):
        """实际生成的SQL包含课程 API 和统一登录角色，不扩散至全部员工。"""
        with patch.dict(os.environ, {'UI_FIXTURE_PASSWORD': 'synthetic-fixture-only'}):
            sql = rbac_sql(protection=PersonnelProtection('fixture', bytes(32), bytes([1])*32))
        self.assertIn("'course-project-management'", sql)
        self.assertIn("(50,'course-user','课程系统用户'", sql)
        self.assertIn("INSERT INTO role_permissions VALUES(51,1000);", sql)
        self.assertNotIn("(52,'student'", sql)
        self.assertIn("'GET','/auth/users/{userId}'", sql)
        self.assertNotIn('/identity/users/', sql)
        self.assertIn('INSERT INTO user_roles VALUES(5,50),(6,50),(8,51),(9,50),(10,50);', sql)
        apis = re.findall(r"INSERT INTO api_resources VALUES\(\d+,2,'([^']+)','([^']+)'", sql)
        self.assertEqual(24, len(apis))
        self.assertEqual(24, len(set(apis)))

    def test_tc_r32_dedicated_fixtures_separate_admission_and_profile_bindings(self):
        """专用夹具分别覆盖准入角色、本地档案及真实课程对象关系。"""
        with patch.dict(os.environ, {'UI_FIXTURE_PASSWORD': 'synthetic-fixture-only'}):
            rbac = rbac_sql(r32=True, protection=PersonnelProtection('fixture', bytes(32), bytes([1])*32))
        course = teacher_sql(r32=True)
        self.assertIn("(58,'r32-menu-only'", rbac)
        self.assertIn('(7,58),(11,58)', rbac)
        self.assertNotIn('(58,1000)', rbac)
        self.assertIn("(53,'course-login-only'", rbac)
        self.assertIn("(56,'r32-login-source'", rbac)
        self.assertIn('VALUES(56,1000)', rbac)
        self.assertIn("(57,'r32-direct-login-only'", rbac)
        self.assertIn('(57,1000)', rbac)
        self.assertIn('INSERT INTO user_roles VALUES(33,57);', rbac)
        self.assertNotIn('VALUES(53,1000)', rbac)
        self.assertIn('INSERT INTO role_inheritance(role_id,parent_role_id) VALUES(53,56);', rbac)
        self.assertNotRegex(rbac, r'INSERT INTO user_roles VALUES[^;]*\(\d+,56\)')
        self.assertIn('(20,50),(21,50)', rbac)
        self.assertIn('(23,51),(23,53)', rbac)
        self.assertIn("(54,'course-teacher-label','课程教师资格'", rbac)
        self.assertIn("(55,'course-student-label','课程学生资格'", rbac)
        self.assertIn('(18,53),(19,53)', rbac)
        self.assertIn('(31,53)', rbac)
        self.assertNotIn('(31,50)', rbac)
        self.assertNotIn('(31,52)', rbac)
        self.assertRegex(rbac, r'UPDATE users SET phone=CONVERT\([^\n]+ WHERE id=25;')
        self.assertNotIn("UPDATE users SET phone='ui-user-24'", rbac)
        for user_id in (26, 27):
            self.assertRegex(rbac, r'UPDATE users SET phone=NULL,phone_lookup=NULL,enabled=0,'
                             rf'info_signature=CONVERT\([^\n]+ WHERE id={user_id};')
        self.assertIn("(13,'','ui-user-13'", course)
        self.assertIn("(14,'17','ui-user-14'", course)
        self.assertIn("(15,NULL,'ui-user-15'", course)
        self.assertIn("(16,'28','ui-user-16'", course)
        self.assertIn("(22,'29','ui-user-22'", course)
        self.assertIn("(24,'22','r32-occupied-teacher'", course)
        self.assertIn("'r32-missing-teacher'", course)
        self.assertIn("'r32-missing-student'", course)
        self.assertIn("(32,'','ui-user-32'", course)
        self.assertIn("(31,'31','ui-user-31'", course)
        self.assertIn("(33,'31','ui-user-31'", course)
        self.assertIn("VALUES(1,19,1,'manual'", course)
        self.assertNotIn("VALUES(2,19,2,'manual'", course)
        self.assertEqual(2, course.count("'ui-user-24'"))
        self.assertNotIn('r32-occupied-teacher', teacher_sql())


if __name__ == '__main__':
    unittest.main()
