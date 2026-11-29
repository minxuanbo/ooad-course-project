"""R26 覆盖本部教师、分公司学生及双系统同一管理员的首次分配规则。"""
import copy
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from initialize_course_integration import course_bindings_sql, manifest, plan_initialization


if __package__:
    from .course_initialization_fixture import CourseInitializationFixture
else:
    from course_initialization_fixture import CourseInitializationFixture


class R26CourseInitializationTest(CourseInitializationFixture, unittest.TestCase):
    def test_tc_r26_headquarters_leader_and_ordinary_employee_are_teachers(self):
        """本部教师覆盖部门普通员工，不能只取根直属领导。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        self.assertEqual([1, 2, 3], plan['teachers'])
        self.assertEqual([4, 5], plan['students'])

    def test_tc_r26_branch_leader_is_student_and_same_admin_manages_both(self):
        """分公司领导仍是学生，初始admin兼具教师与课程管理员。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        self.assertEqual([1], plan['administrators'])
        self.assertIn(4, plan['students'])
        self.assertEqual(5, len(plan['teachers']) + len(plan['students']))
        self.assertFalse(set(plan['teachers']) & set(plan['students']))

    def test_tc_r26_unknown_account_source_is_rejected(self):
        """账号来源不完整不能猜测其课程身份。"""
        self.snapshot['sources'].pop()
        with self.assertRaisesRegex(ValueError, 'SOURCE_MAPPING_INCOMPLETE'):
            plan_initialization(self.snapshot, self.configuration, self.catalog)

    def test_tc_r26_source_company_must_match_organization_branch(self):
        """分公司子树不能因错误的本部标签被授教师。"""
        self.snapshot['sources'][-1]['cells'][2] = '总公司'
        with self.assertRaisesRegex(ValueError, 'SOURCE_ORGANIZATION_MISMATCH'):
            plan_initialization(self.snapshot, self.configuration, self.catalog)

    def test_tc_r26_initial_administrator_must_retain_real_rbac_qualification(self):
        """独立维护来源仍须启用、根直属且具有有效五级角色。"""
        self.snapshot['users'][0]['level'] = 4
        with self.assertRaisesRegex(ValueError, 'INITIAL_ADMIN_INVALID'):
            plan_initialization(self.snapshot, self.configuration, self.catalog)

    def test_tc_r26_every_eligible_rbac_administrator_gets_course_admin(self):
        """未来合法取得根直属五级的用户同样由初次计划识别。"""
        self.snapshot['users'][1]['level'] = 5
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        self.assertEqual([1, 2], plan['administrators'])

    def test_tc_r26_catalog_and_role_configuration_are_explicit(self):
        """接入角色取配置，通用RBAC本体不决定teacher或student编码。"""
        self.configuration['roles']['teacher'] = 'configured-teacher'
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        self.assertEqual('configured-teacher', plan['role_codes']['teacher'])
        self.assertEqual('course-project-management', plan['system'])

    def test_tc_r26_source_order_does_not_change_plan(self):
        """计划按稳定用户ID排序，不因查询返回顺序改变。"""
        expected = plan_initialization(self.snapshot, self.configuration, self.catalog)
        reordered = copy.deepcopy(self.snapshot)
        reordered['users'].reverse()
        reordered['sources'].reverse()
        self.assertEqual(expected, plan_initialization(reordered, self.configuration, self.catalog))

    def test_tc_r26_receipt_does_not_reset_runtime_role_or_display_changes(self):
        """回执不因后续角色撤回、启停或显示名变化而驱动重新初始化。"""
        before = manifest(self.snapshot, self.configuration, self.catalog)
        changed = copy.deepcopy(self.snapshot)
        changed['users'][0].update(level=1, enabled=False, name='运行期新名称')
        self.assertEqual(before, manifest(changed, self.configuration, self.catalog))

    def test_tc_r26_source_change_invalidates_receipt(self):
        """原件来源变化不能冒用旧回执重新授予。"""
        before = manifest(self.snapshot, self.configuration, self.catalog)
        self.snapshot['sources'][-1]['cells'][0] = '来源已变化'
        self.assertNotEqual(before, manifest(self.snapshot, self.configuration, self.catalog))

    def test_tc_r26_existing_matching_course_binding_is_preserved(self):
        """中断后重试保留已建身份，不覆盖姓名、职称或创建时间。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        teachers = [{'user_id': str(i), 'no': plan['people'][i - 1]['username']} for i in (1, 2, 3)]
        students = [{'user_id': str(i), 'no': plan['people'][i - 1]['username']} for i in (4, 5)]
        sql = course_bindings_sql(plan, teachers, students)
        self.assertNotIn('INSERT INTO teacher', sql)
        self.assertNotIn('INSERT INTO student', sql)
        self.assertNotIn('UPDATE', sql)

    def test_tc_r26_conflicting_course_identity_is_rejected(self):
        """同一user_id不能从学生表被静默改造成教师身份。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        with self.assertRaisesRegex(ValueError, 'COURSE_BINDING_CONFLICT'):
            course_bindings_sql(plan, [], [{'user_id': '3', 'no': '0003'}])

    def test_tc_r26_deleted_teacher_is_not_silently_restored(self):
        """已有删除标记的教师记录不能由首次接入脚本擅自恢复。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        with self.assertRaisesRegex(ValueError, 'COURSE_BINDING_CONFLICT'):
            course_bindings_sql(plan, [{'user_id': '3', 'no': '0003', 'deleted': True}], [])


if __name__ == '__main__':
    unittest.main()
