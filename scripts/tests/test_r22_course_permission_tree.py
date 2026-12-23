"""R22 覆盖课程首次发布的独立登录资格、业务分组和旧回执。"""
import json
import os
import re
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from initialize_course_integration import initialize, manifest, plan_initialization, rbac_initialization_sql, sql_text
from personnel_protection import PersonnelProtection

if __package__:
    from .course_initialization_fixture import CourseInitializationFixture
else:
    from course_initialization_fixture import CourseInitializationFixture


class R22CoursePermissionTreeTest(CourseInitializationFixture, unittest.TestCase):
    def setUp(self):
        """读取仓库的真实课程目录，只使用测试夹具人员和来源。"""
        super().setUp()
        directory = Path(__file__).resolve().parents[2] / 'integrations/course'
        self.configuration = json.loads((directory / 'initialization.json').read_text(encoding='utf-8'))
        self.catalog = json.loads((directory / 'catalog.json').read_text(encoding='utf-8'))
        self.protection = PersonnelProtection('fixture', bytes(32), bytes([1]) * 32)

    def test_tc_r22_course_initialization_organizes_existing_permissions_without_new_grants(self):
        """新目录的登录、菜单和操作关系与当前课程导航一致。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        sql = '\n'.join(rbac_initialization_sql(
            plan, self.configuration, self.catalog, self.protection))
        permissions = [line for line in sql.splitlines() if line.startswith('INSERT INTO permissions(')]
        groups = {
            'MCO': ('MCOR', 'MCOE', 'MCOD', 'MCOT', 'CV', 'CR', 'CRS', 'CE', 'CD', 'CC', 'CTM'),
            'MTR': ('MTRC', 'MTRE', 'MTRD', 'MTRM', 'TC', 'TE', 'TD', 'TCM'),
            'MTE': ('MTEC', 'MTEE', 'MTED', 'MTEL', 'TV', 'TEC', 'TEE', 'TED', 'UL'),
            'MLG': ('AV',),
        }
        self.assertEqual(len(self.catalog['display']) + len(self.catalog['routes']), len(permissions))
        self.assertIn(','.join(map(sql_text, ('LOGIN', '应用登录资格', 'MENU'))), permissions[0])
        self.assertTrue(any(','.join(map(sql_text, ('MCO', '课程管理', 'MENU'))) in line for line in permissions))
        self.assertTrue(any(','.join(map(sql_text, ('MCOR', '审核课程按钮', 'BUTTON'))) in line for line in permissions))
        self.assertTrue(any(','.join(map(sql_text, ('CR', '审核课程', 'API'))) in line for line in permissions))
        self.assertEqual(sum(map(len, groups.values())), sql.count('UPDATE permissions child'))
        self.assertNotIn('AND parent.code=' + sql_text('LOGIN'), sql)
        for root in ('LOGIN', 'MCO', 'MTR', 'MTE', 'MLG', 'IDR', 'IDU'):
            with self.subTest(root=root):
                self.assertNotIn('AND child.code=' + sql_text(root), sql)
        for parent, children in groups.items():
            for child in children:
                with self.subTest(parent=parent, child=child):
                    self.assertIn('AND parent.code=' + sql_text(parent)
                                  + ' SET child.parent_id=parent.id WHERE child.system_id=@course_system'
                                  + ' AND child.code=' + sql_text(child), sql)
        self.assertEqual(2, sql.count('INSERT INTO roles('))
        self.assertEqual(1, sql.count('VALUES(@course_user,@course_permission)'))
        self.assertIn('VALUES(@course_user,@course_permission)', sql.split(permissions[1], 1)[0])
        self.assertEqual(len(permissions), sql.count('VALUES(@course_administrator,@course_permission)'))
        self.assertIn(sql_text('course-user') + ',' + sql_text('课程系统用户'), sql)
        self.assertIn(sql_text('course-admin') + ',' + sql_text('课程管理员'), sql)
        grants = [line for line in sql.splitlines() if line.startswith('INSERT INTO user_roles')]
        self.assertCountEqual(grants, [
            f"INSERT INTO user_roles VALUES({ident},@course_{'administrator' if ident == 1 else 'user'});"
            for ident in range(1, 6)])
        route_count = len({tuple(route) for entries in self.catalog['routes'].values() for route in entries})
        self.assertEqual(route_count, sql.count('INSERT INTO api_resources('))
        self.assertEqual(sum(map(len, self.catalog['routes'].values())), sql.count('INSERT INTO permission_apis'))
        self.assertIn('VALUES(@course_system,' + sql_text('LOGIN') + ');', sql)

    def test_tc_r22_browser_fixture_keeps_actual_menu_hierarchy_and_read_mappings(self):
        """浏览器演示库的业务操作应可展开，登录独立，菜单只映射自身读取。"""
        from course_integration_fixture import rbac_sql

        with patch.dict(os.environ, {'UI_FIXTURE_PASSWORD': 'R22-synthetic-only'}):
            sql = rbac_sql(r32=True, protection=self.protection)
        rows = re.findall(r"INSERT INTO permissions VALUES\((\d+),[12],(NULL|\d+),'([^']+)'", sql)
        ids = {code: ident for ident, _, code in rows}
        parents = {code: parent for _, parent, code in rows}
        self.assertEqual('NULL', parents['rbac.login'])
        self.assertEqual('NULL', parents['LOGIN'])
        for menu in ('rbac.departments.menu', 'rbac.workspace', 'rbac.roles.menu',
                     'rbac.resources.menu', 'rbac.systems.menu', 'rbac.logs.menu', 'rbac.roles.constraints.menu', *self.configuration['menuCodes']):
            self.assertEqual('NULL', parents[menu])
            if menu.startswith('rbac.'):
                self.assertIn(f'INSERT INTO role_permissions VALUES(1,{ids[menu]});', sql)
        for code, menu in self.configuration['permissionParents'].items():
            self.assertEqual(ids[menu], parents[code])
        for code, menu in [('rbac.departments.create', 'rbac.departments.menu'),
                           ('rbac.users.create', 'rbac.workspace'),
                           ('rbac.users.profile.write', 'rbac.workspace'), ('rbac.departments.tree.read', 'rbac.workspace'),
                           ('rbac.roles.hierarchy.write', 'rbac.roles.menu'), ('rbac.apis.write', 'rbac.resources.menu'),
                           ('rbac.systems.create', 'rbac.systems.menu'), ('rbac.logs.detail.read', 'rbac.logs.menu')]:
            self.assertEqual(ids[menu], parents[code])
        for code, menu in [('rbac.roles.permissions.read', 'rbac.roles.menu'),
                           ('rbac.resources.apis.read', 'rbac.resources.menu'),
                           ('rbac.logs.detail.read', 'rbac.logs.menu')]:
            self.assertEqual(ids[menu], parents[code])
        routes = dict(re.findall(r"INSERT INTO api_resources VALUES\((\d+),1,'GET','([^']+)'", sql))
        grants = re.findall(r"INSERT INTO permission_apis VALUES\((\d+),(\d+)\)", sql)
        for menu, path in [('rbac.roles.menu', '/api/roles/{id}/permissions'),
                           ('rbac.resources.menu', '/api/permissions/{id}/apis'),
                           ('rbac.logs.menu', '/api/authorization-logs/{id}')]:
            self.assertIn(path, [routes[api] for permission, api in grants if permission == ids[menu]])
        self.assertCountEqual(['/api/users', '/api/departments/tree'],
                              [routes[api] for permission, api in grants if permission == ids['rbac.workspace']])

    def test_tc_r22_bootstrap_reuses_receipt_generated_before_tree_configuration(self):
        """旧回执匹配时跳过两库写入，避免既有目录和授权被重置。"""
        previous_configuration = dict(self.configuration)
        previous_configuration.pop('permissionParents')
        old_receipt = manifest(self.snapshot, previous_configuration, self.catalog)
        rbac = Mock()
        rbac.rows.return_value = [{'hash': old_receipt}]
        course = Mock()
        with (patch('initialize_course_integration.protected_snapshot', return_value=self.snapshot),
              patch.object(PersonnelProtection, 'from_runtime', return_value=self.protection)):
            result = initialize(rbac, course, self.configuration, self.catalog, True)
        self.assertTrue(result['skipped'])
        self.assertFalse(result['applied'])
        rbac.execute.assert_not_called()
        course.rows.assert_not_called()
        course.execute.assert_not_called()

    def test_tc_r22_invalid_menu_tree_is_rejected_before_publication(self):
        """任何目录环、错误父级或外部节点都不能进入首次 SQL。"""
        plan = plan_initialization(self.snapshot, self.configuration, self.catalog)
        for parents in ({'MCO': 'MCO'}, {'MCO': 'MTR', 'MTR': 'MCO'}, {'TC': 'TE'},
                        {'missing': 'MCO'}, {'LOGIN': 'MCO'}, {'MCO': 'LOGIN'}, {'IDR': 'LOGIN'}):
            with self.subTest(parents=parents), self.assertRaisesRegex(ValueError, 'COURSE_PERMISSION_TREE_INVALID'):
                config = {**self.configuration, 'permissionParents': parents}
                rbac_initialization_sql(plan, config, self.catalog, self.protection)


if __name__ == '__main__':
    unittest.main()
