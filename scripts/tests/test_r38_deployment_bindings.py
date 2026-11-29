"""R38 老师首次导入名单与RBAC数字subject绑定，业务对象主键不得重建。"""
import unittest
import os
import sys
from unittest.mock import patch


if __package__:
    from .deployment_bindings_fixture import DeploymentBindingsFixture, module
else:
    from deployment_bindings_fixture import DeploymentBindingsFixture, module


class R38DeploymentBindingsTest(DeploymentBindingsFixture, unittest.TestCase):
    def test_tc_r38_startup_cannot_run_offline_first_install(self):
        """普通运行阶段拒绝初始化，不能因重启再次恢复删除的应用或授权。"""
        with patch.dict(os.environ, {'INITIALIZATION_PHASE': 'runtime'}), patch.object(sys, 'argv', ['initializer']), patch.object(module, 'Database') as database:
            with self.assertRaisesRegex(ValueError, 'OFFLINE_FIRST_INSTALL_REQUIRED'):
                module.main()
            database.assert_not_called()


if __name__ == '__main__':
    unittest.main()
