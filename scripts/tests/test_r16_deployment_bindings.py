"""R16 老师首次导入名单与RBAC数字subject绑定，业务对象主键不得重建。"""
import unittest
import os
import sys
from unittest.mock import patch


if __package__:
    from .deployment_bindings_fixture import DeploymentBindingsFixture, module
else:
    from deployment_bindings_fixture import DeploymentBindingsFixture, module


class R16DeploymentBindingsTest(DeploymentBindingsFixture, unittest.TestCase):
    def test_tc_r16_first_install_only_adds_explicit_course_application(self):
        """核心首次授权已有RBAC，部署入口只显式配置真实课程，不导入Excel模拟系统。"""
        for apply in (False, True):
            with self.subTest(apply=apply), patch.dict(os.environ, {'INITIALIZATION_PHASE': 'offline-first-install'}), \
                    patch.object(sys, 'argv', ['initializer'] + (['--apply'] if apply else [])), \
                    patch.object(module, 'Database') as database, patch.object(module, 'initialize', return_value={'applied': apply}) as initialize, patch('builtins.print'):
                module.main()
                self.assertEqual(2, database.call_count)
                args = initialize.call_args.args
                self.assertEqual('course-project-management', args[3]['system'])
                self.assertEqual(apply, args[4])
                self.assertEqual(5, len(args))
                self.assertEqual(17, len(set(args[3]['authorities'])))
                self.assertTrue(set(args[3]['authorities']).issubset(args[3]['routes']))


if __name__ == '__main__':
    unittest.main()
