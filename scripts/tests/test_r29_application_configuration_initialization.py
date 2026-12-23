"""R29 课程网关只暴露配置完整且实际获授的短码。"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'integrations/course'))
from local_identity_gateway import course_authorities, project_identity


class R29ApplicationConfigurationInitializationTest(unittest.TestCase):
    def test_tc_r29_only_complete_mappings_grant_access(self):
        """即使上游允许，缺一条路由时课程端也必须拒绝。"""
        routes = [['GET', '/books'], ['GET', '/books/{id}']]
        catalog = {'authorities': ['BK'], 'routes': {'BK': routes}}
        for count in (0, 1, 2):
            with self.subTest(count=count):
                mappings = [{'method': method, 'path': path} for method, path in routes[:count]]
                identity = project_identity(
                    {'permissions': ['BK'], 'permissionApis': {'BK': mappings}}, catalog)
                result = course_authorities('/auth/api-permissions/BK', 200,
                                            {'operationId': 'BK', 'allowed': True}, identity, catalog)
                self.assertEqual((200, {'operationId': 'BK', 'allowed': count == 2}), result)

    def test_tc_r29_unknown_name_cannot_bypass_permissions(self):
        """普通方法名即使收到允许响应也不能替代短码。"""
        status, result = course_authorities('/auth/api-permissions/listBooks', 200,
                                            {'operationId': 'listBooks', 'allowed': True},
                                            {'permissions': ['BK']}, {'authorities': ['BK']})
        self.assertEqual(404, status)
        self.assertEqual('API_OPERATION_NOT_FOUND', result['code'])
