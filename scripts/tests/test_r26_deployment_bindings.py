"""R26 老师首次导入名单与RBAC数字subject绑定，业务对象主键不得重建。"""
import unittest


if __package__:
    from .deployment_bindings_fixture import DeploymentBindingsFixture, module
else:
    from deployment_bindings_fixture import DeploymentBindingsFixture, module


class R26DeploymentBindingsTest(DeploymentBindingsFixture, unittest.TestCase):
    def test_tc_r26_legacy_numbers_rebind_in_place_and_admin_is_added(self):
        sql, report = module.reconcile_bindings(self.plan, self.teachers, self.students)
        self.assertIn("UPDATE teacher SET user_id=", sql)
        self.assertIn('WHERE id=77', sql)
        self.assertIn('WHERE id=88', sql)
        self.assertNotIn('DELETE', sql)
        self.assertEqual(2, report['rebound'])
        self.assertEqual(1, report['created'])
        self.assertIn('INSERT INTO teacher', sql)

    def test_tc_r26_extra_demo_records_are_preserved_without_role_assignment(self):
        self.teachers.append({'id': 90, 'user_id': 'sso-demo', 'no': 'DEMO', 'deleted': False})
        sql, report = module.reconcile_bindings(self.plan, self.teachers, self.students)
        self.assertEqual(1, report['preservedExtraTeachers'])
        self.assertNotIn('WHERE id=90', sql)

    def test_tc_r26_conflicting_existing_bindings_and_identity_kind_are_rejected(self):
        for changed in ('different-sso-user', '6'):
            self.teachers[0]['user_id'] = changed
            with self.assertRaises(ValueError):
                module.reconcile_bindings(self.plan, self.teachers, self.students)
        self.teachers[0]['user_id'] = '0003'
        self.students[0]['no'] = '0003'
        with self.assertRaises(ValueError):
            module.reconcile_bindings(self.plan, self.teachers, self.students)

    def test_tc_r26_already_matching_binding_is_not_rewritten(self):
        self.teachers[0]['user_id'] = '3'
        self.students[0]['user_id'] = '6'
        sql, report = module.reconcile_bindings(self.plan, self.teachers, self.students)
        self.assertEqual(0, report['rebound'])
        self.assertNotIn('UPDATE', sql)


if __name__ == '__main__':
    unittest.main()
