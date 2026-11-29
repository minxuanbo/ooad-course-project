"""首次接入元数据显式安装、边界拒绝与回执保留。"""
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))


class OnboardingInitializationFixture:
    """首次安装不应把协议条件变成默认放行。"""

    def setUp(self):
        self.operation = {'system': 'example', 'operationId': 'readExample', 'method': 'GET',
                          'path': '/examples/{id}', 'requiresPermission': True,
                          'permissionRoles': ['teacher', 'course-admin']}
