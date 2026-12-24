"""TC-R32 用原版课程的教师和学生入口验证本地档案及统一授权。"""

from contextlib import contextmanager
import json
from pathlib import Path


class CourseLoginProbe:
    """对一次性双库夹具调用真实 HTTP，不输出令牌与口令。"""

    def __init__(self, verification):
        self.request = verification.request
        self.password = verification.password
        self.rbac = verification.rbac
        self.course = verification.course
        self.verification = verification

    def run(self):
        """先核对角色与档案分离，再临时撤回夹具管理员的全局权限。"""
        for ident, role in ((5, 'teacher'), (9, 'student')):
            with self.session(ident, role) as (_, user):
                assert user['roles'] == ['course-user']
                assert user['permissions'] == ['LOGIN']
        with self.session(8, 'teacher') as (token, user):
            assert user['roles'] == ['course-admin']
            assert 'LOGIN' in user['permissions'] and 'CV' in self.codes(token)
            self.request('未任课且不是课程组长的管理员不能读取教学班', self.course,
                         '/courses/2/classes', 403, token=token)
        for ident, role in ((18, 'teacher'), (19, 'student'), (31, 'teacher'), (31, 'student')):
            with self.session(ident, role) as (token, user):
                assert user['roles'] == ['course-login-only']
                assert user['permissions'] == ['LOGIN']
                assert not self.codes(token)
                self.request('仅登录不能查看全部课程', self.course, '/admin/courses', 403, token=token)
                if ident == 18:
                    items = self.request('教师读取任课课程', self.course, '/teacher/courses', 200, token=token)
                    assert any(item['id'] == 1 for item in items['items'])
                if ident == 19:
                    page = self.request('学生只见本人选课', self.course, '/me/courses?termId=1', 200, token=token)
                    assert [item['id'] for item in page['items']] == [1]
                    self.request('学生不能读取教师里程碑', self.course, '/courses/1/milestones', 403, token=token)
        self.verify_rejections()
        self.verify_global_access()

    def verify_rejections(self):
        """分别识别 RBAC 已准入但缺档案、错选入口、账号口令错误和未授权。"""
        body = {'username': self.account(33), 'password': self.password, 'systems': ['course-project-management']}
        identity = self.request('无档案员工通过 RBAC 准入', self.rbac, '/auth/login', 200, 'POST', body=body)
        token = identity['accessToken']
        try:
            assert not self.codes(token)
            for role in ('teacher', 'student'):
                self.login(33, role, 404, 'LOGIN_ACCOUNT_NOT_FOUND')
        finally:
            self.logout(token)
        self.login(8, 'student', 404, 'LOGIN_ACCOUNT_NOT_FOUND')
        self.login(14, 'teacher', 403)
        self.login(16, 'student', 403)
        self.login(18, 'student', 404, 'LOGIN_ACCOUNT_NOT_FOUND')
        self.login(19, 'teacher', 404, 'LOGIN_ACCOUNT_NOT_FOUND')
        self.login(18, 'admin', 400)
        self.login(18, 'teacher', 401, password='invalid-fixture-credential')
        for ident, role in ((7, 'teacher'), (11, 'student')):
            self.login(ident, role, 403)

    def verify_global_access(self):
        """教师入口填充安全上下文，原会话权限应随授权变更即时更新。"""
        q = self.request
        with self.session(23, 'teacher') as (token, _), self.management_session('TC-R32-H') as admin:
            catalog = Path(__file__).resolve().parents[1] / 'integrations/course/catalog.json'
            expected = json.loads(catalog.read_text(encoding='utf-8'))['authorities']
            assert set(expected).issubset(self.codes(token))
            for code in expected:
                assert q('核对单项 ' + code, self.rbac, '/auth/api-permissions/' + code, 200,
                         token=token) == {'operationId': code, 'allowed': True}
            q('教师获授全局查询', self.course, '/admin/courses', 200, token=token)
            q('用户目录', self.course, '/teachers', 200, token=token)
            with self.verification.temporary_permissions(admin):
                q('只保留另一角色的登录资格', self.rbac, '/api/roles/51/permissions', 200,
                  'PUT', admin, {'ids': []})
                assert not self.codes(token)
                q('撤权后原令牌被拒绝', self.course, '/admin/courses', 403, token=token)
            q('恢复后原令牌可读', self.course, '/admin/courses', 200, token=token)

    def codes(self, token):
        """后端集合必须为去重数组，排除菜单和登录资格。"""
        result = self.request('核对授权码集合', self.rbac, '/auth/api-permissions', 200, token=token)
        codes = result['operationIds']
        assert isinstance(codes, list) and codes == sorted(set(codes))
        assert not set(codes).intersection({'LOGIN', 'MCO', 'MTR', 'createTerm'})
        return codes

    def login(self, ident, role, status=200, code=None, password=None):
        """角色参数是课程入口，RBAC 角色名不参与组装。"""
        body = {'account': self.account(ident), 'role': role, 'password': password or self.password}
        result = self.request(f'TC-R32 {role} {ident}', self.course, '/login', status, 'POST',
                              body=body, expected_code=code)
        if status != 200:
            assert not result.get('accessToken')
        return result

    @contextmanager
    def session(self, ident, role):
        """验证登录结果只选择本次请求的档案，最后撤销令牌。"""
        result = self.login(ident, role)
        token, user = result['accessToken'], result['user']
        try:
            assert str(user['userId']) == str(ident)
            assert user[role + 'Id'] == (33 if ident == 31 and role == 'student' else ident)
            assert user.get('teacherId' if role == 'student' else 'studentId') is None
            yield token, user
        finally:
            self.logout(token)

    def logout(self, token):
        """外部会话退出后无法再读取集合。"""
        self.request('结束应用会话', self.rbac, '/auth/logout', 204, 'POST', token)
        self.request('退出后拒绝', self.rbac, '/auth/api-permissions', 401, token=token)

    @contextmanager
    def management_session(self, label):
        """使用独立管理会话修改隔离夹具。"""
        result = self.request(f'{label} 取得夹具管理会话', self.rbac, '/api/auth/login', 200, 'POST',
                              body={'account': 'ui-admin', 'password': self.password})
        token = result['data']['token']
        try:
            yield token
        finally:
            self.request(f'{label} 结束管理会话', self.rbac, '/api/auth/logout', 200, 'POST', token=token)

    @staticmethod
    def account(ident):
        """返回预置在隔离库中的虚构账号。"""
        return f'ui-user-{ident:02}'
