"""老师首次导入名单与RBAC数字subject绑定，业务对象主键不得重建。"""
import importlib.util
from pathlib import Path

source = Path(__file__).resolve().parents[2] / 'deploy/initialize_deployment.py'
spec = importlib.util.spec_from_file_location('deployment_initializer', source)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class DeploymentBindingsFixture:
    """只校正首发隔离库，不能把旧工号当成新的JWT数字主键。"""

    def setUp(self):
        self.plan = {'people': [
            {'id': 10001, 'username': 'admin', 'name': '管理员', 'department': '总公司', 'teacher': True},
            {'id': 3, 'username': '0003', 'name': '本部教师', 'department': '办公室', 'teacher': True},
            {'id': 6, 'username': '0006', 'name': '分公司学生', 'department': '分公司', 'teacher': False}]}
        self.teachers = [{'id': 77, 'user_id': '0003', 'no': '0003', 'deleted': False}]
        self.students = [{'id': 88, 'user_id': '0006', 'no': '0006', 'status': 'active'}]
