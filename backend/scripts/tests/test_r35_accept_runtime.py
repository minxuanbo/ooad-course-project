"""R35 验收工具的错库配置前置保护；不连接或模拟业务数据库行为。"""

import unittest
from unittest.mock import patch


if __package__:
    from .accept_runtime_fixture import AcceptanceEnvironmentFixture, PROBE
else:
    from accept_runtime_fixture import AcceptanceEnvironmentFixture, PROBE


class R35AcceptanceEnvironmentTest(AcceptanceEnvironmentFixture, unittest.TestCase):
    def test_tc_r35_external_sources(self):
        """私有资料目录由测试环境显式指定，不能依赖当前工作目录。"""
        with patch.object(PROBE, 'ENV', {'RBAC_TEST_EXCEL_DIR': str(PROBE.LOCAL)}):
            self.assertEqual(PROBE.source_directory(), PROBE.LOCAL.resolve())

    def test_tc_r35_rejects_spring_and_jvm_overrides_before_database_contact(self):
        """覆盖数据源、JSON、配置位置、profile及JVM/loader注入，全部在接库前失败。"""
        for key in ('SPRING_DATASOURCE_URL', 'spring.datasource.url', 'SPRING_APPLICATION_JSON',
                    'SPRING_CONFIG_LOCATION', 'SPRING_CONFIG_ADDITIONAL_LOCATION', 'SPRING_PROFILES_ACTIVE',
                    'spring.config.import', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'LOADER_MAIN', 'LOADER_PATH'):
            with self.subTest(key=key), patch.object(PROBE, 'ENV', dict(self.environment(), **{key: 'override'})), \
                    patch.object(PROBE, 'sql', side_effect=RuntimeError('已经接触数据库')) as database:
                with self.assertRaisesRegex(RuntimeError, '额外Spring/JVM配置'):
                    PROBE.prepare()
                database.assert_not_called()

    def test_tc_r35_clean_environment_reaches_private_database_verification(self):
        """正常输入应进入私有实例核实，不能为通过拒绝测试而一律报错。"""
        with patch.object(PROBE, 'ENV', self.environment()), \
                patch.object(PROBE, 'sql', side_effect=RuntimeError('私有实例核实入口')):
            with self.assertRaisesRegex(RuntimeError, '私有实例核实入口'):
                PROBE.prepare()

    def test_tc_r35_only_verified_properties_enter_java_environment(self):
        """无关环境与非规范同名配置不会进入Java，保留已校验的精确数据源配置。"""
        environment = dict(self.environment(), SERVER_PORT='1', rbac_core_db_url='jdbc:mysql://other/rbac_core')
        with patch.object(PROBE, 'ENV', environment), \
                patch.object(PROBE, 'sql', side_effect=RuntimeError('私有实例核实入口')):
            with self.assertRaisesRegex(RuntimeError, '私有实例核实入口'):
                PROBE.prepare()
            self.assertEqual(PROBE.JAVA_ENV['RBAC_CORE_DB_URL'], environment['RBAC_CORE_DB_URL'])
            self.assertNotIn('SERVER_PORT', PROBE.JAVA_ENV)
            self.assertNotIn('rbac_core_db_url', PROBE.JAVA_ENV)

    def test_tc_r35_audit_acceptance_requires_direct_private_replica_set(self):
        """审计验收拒绝会发现其他主机的连接，前置检查不会写入任何数据库。"""
        uri = 'mongodb://127.0.0.1:27027/rbac_audit?replicaSet=rbac-audit'
        with patch.object(PROBE, 'ENV', dict(self.environment(), RBAC_AUDIT_MONGO_URI=uri)), \
                patch.object(PROBE, 'sql') as database:
            with self.assertRaisesRegex(RuntimeError, 'MongoDB'):
                PROBE.prepare()
            database.assert_not_called()


if __name__ == '__main__':
    unittest.main()
