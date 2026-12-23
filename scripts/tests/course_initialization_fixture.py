"""覆盖本部教师、分公司学生及双系统同一管理员的首次分配规则。"""
import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from personnel_protection import PersonnelProtection


class CourseInitializationFixture:
    """用本部普通员工与分公司领导对照，避免把RBAC级别当课程身份。"""

    def load_course_catalog(self):
        """为生成 SQL 的测试加载真实目录和固定的虚构密钥。"""
        directory = Path(__file__).resolve().parents[2] / 'integrations/course'
        self.configuration = json.loads((directory / 'initialization.json').read_text(encoding='utf-8'))
        self.catalog = json.loads((directory / 'catalog.json').read_text(encoding='utf-8'))
        self.protection = PersonnelProtection('fixture', bytes(32), bytes([1]) * 32)

    def setUp(self):
        """建立来源完整的最小组织，含本部部门与分公司子树。"""
        self.configuration = {
            'seedKey': 'course-initial-identity-v1', 'headquartersSourceKey': '总公司',
            'roles': {'user': 'course-user', 'administrator': 'course-admin'},
        }
        self.catalog = {'system': 'course-project-management', 'display': ['LOGIN', 'MTR'],
                        'routes': {'TC': [['POST', '/terms']]},
                        'names': {'LOGIN': '课程登录资格', 'MTR': '学期管理', 'TC': '新建学期'}}
        self.snapshot = {
            'departments': [
                {'id': 1, 'name': '总公司', 'parent_id': None, 'type': 'HEADQUARTERS'},
                {'id': 2, 'name': '总部办公室', 'parent_id': 1, 'type': 'DEPARTMENT'},
                {'id': 3, 'name': '桥梁分公司', 'parent_id': 1, 'type': 'COMPANY'},
                {'id': 4, 'name': '桥梁项目', 'parent_id': 3, 'type': 'PROJECT'},
            ],
            'users': [
                {'id': 1, 'username': 'admin', 'name': '维护员', 'department_id': 1, 'level': 5, 'enabled': True},
                {'id': 2, 'username': '0002', 'name': '本部领导', 'department_id': 1, 'level': 4, 'enabled': True},
                {'id': 3, 'username': '0003', 'name': '本部员工', 'department_id': 2, 'level': 1, 'enabled': True},
                {'id': 4, 'username': '0004', 'name': '分公司领导', 'department_id': 3, 'level': 4, 'enabled': True},
                {'id': 5, 'username': '0005', 'name': '项目员工', 'department_id': 4, 'level': 1, 'enabled': True},
            ],
            'sources': [
                {'kind': 'ORGANIZATION', 'key': '总公司', 'department_id': 1, 'user_id': None, 'cells': ['总公司', '', '']},
                {'kind': 'BOOTSTRAP', 'key': 'admin', 'user_id': 1, 'department_id': None, 'cells': []},
            ],
            'admin_role_ids': [10],
        }
        for user in self.snapshot['users'][1:]:
            company = '总公司' if user['id'] in (2, 3) else '桥梁分公司'
            self.snapshot['sources'].append({
                'kind': 'EMPLOYEE', 'key': user['username'], 'user_id': user['id'],
                'department_id': None, 'cells': [user['name'], user['username'], company, '', '', ''],
            })
