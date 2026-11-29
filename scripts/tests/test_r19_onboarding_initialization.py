"""R19 首次接入元数据显式安装、边界拒绝与回执保留。"""
import json
from pathlib import Path
import sys
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

if __package__:
    from .onboarding_initialization_fixture import OnboardingInitializationFixture
else:
    from onboarding_initialization_fixture import OnboardingInitializationFixture


class R19OnboardingInitializationTest(OnboardingInitializationFixture, unittest.TestCase):
    def test_tc_r19_course_controlled_operations_have_real_api_mappings(self):
        """首次配置的每个全局受控操作均须具备同应用真实API及短码映射。"""
        root = Path(__file__).resolve().parents[2]
        catalog = json.loads((root / 'integrations/course/catalog.json').read_text(encoding='utf-8'))
        operations = json.loads((root / 'integrations/course/operations.json').read_text(encoding='utf-8'))['operations']
        mapped = {tuple(route) for routes in catalog['routes'].values() for route in routes}
        missing = [operation['operationId'] for operation in operations
                   if operation['requiresPermission'] and (operation['method'], operation['path']) not in mapped]
        self.assertEqual([], missing)
