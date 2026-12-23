"""R29 验证当前接入配置可生成完整、真实的空库夹具，不连接数据库。"""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from course_integration_fixture import course_catalog, rbac_sql


class R29CourseIntegrationFixtureTest(unittest.TestCase):
    def test_tc_r29_user_lookup_uses_teacher_real_route(self):
        """身份查询登记必须对应老师现有Controller，拒绝先前错误模板。"""
        _, routes = course_catalog()
        self.assertEqual([('GET', '/auth/users/{userId}')], routes['UL'])
        self.assertEqual([('POST', '/courses/{courseId}/reset-to-application')], routes['CRS'])


if __name__ == '__main__':
    unittest.main()
