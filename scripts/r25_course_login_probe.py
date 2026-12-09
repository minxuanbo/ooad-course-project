"""使用一次性隔离夹具验证课程统一登录和本地身份分流。"""

from contextlib import contextmanager


class CourseLoginProbe:
    """通过真实课程和 RBAC HTTP 接口验证 R25。"""

    def __init__(self, verification):
        self.request = verification.request
        self.password = verification.password
        self.rbac = verification.rbac
        self.course = verification.course

    def run(self):
        """先核对专用夹具，再执行含临时应用状态修改的用例。"""
        self.verify_bound_profiles()
        self.verify_no_or_both_profiles()
        self.verify_credentials()
        self.verify_admission()
        self.verify_role_independence()
        self.verify_other_subject_bindings()
        self.verify_unbound_rosters()
        self.verify_business_access()

    def verify_bound_profiles(self):
        """TC-R25-A 仅有 LOGIN 的账号按已绑定档案进入教师或学生端。"""
        for ident, teacher, student in ((18, 18, None), (19, None, 19)):
            label = f'TC-R25-A 已绑定档案 {ident}'
            with self.course_session(label, ident, teacher=teacher, student=student,
                                     legacy_role='teacher' if teacher else None) as (_, user):
                assert user['roles'] == ['course-login-only'] and user['permissions'] == ['LOGIN'], label
        with self.course_session('TC-R25-A 手机号登录识别同一教师绑定', 18, teacher=18, account='13900000018'):
            pass

    def verify_no_or_both_profiles(self):
        """TC-R25-B 无本地身份的账号保持已登录，两种身份独立投影。"""
        with self.course_session('TC-R25-B 无课程档案', 12) as (_, user):
            assert {'teacher', 'student'}.issubset(user['roles'])
            assert user.get('number') is None and user.get('name') is None
        label = 'TC-R25-B 仅有课程 LOGIN 且无 RBAC 师生角色和课程档案'
        with self.course_session(label, 33) as (token, user):
            assert user['roles'] == ['r25-direct-login-only'] and user['permissions'] == ['LOGIN'], label
            for path in ('/teacher/courses', '/me/courses'):
                self.request(f'{label} 拒绝 {path}', self.course, path, 403, token=token)
        with self.course_session('TC-R25-B 同时关联教师和学生', 31, teacher=31, student=33) as (_, user):
            assert user['roles'] == ['course-login-only']

    def verify_credentials(self):
        """TC-R25-C 错误口令、停用、不存在、标识歧义均由 RBAC 拒绝。"""
        wrong_password = self.password + '!' if len(self.password.encode('utf-8')) < 72 else 'wrong-r25-password'
        for description, account, password in (
            ('错误口令', self.account(18), wrong_password),
            ('账号停用', self.account(26), self.password),
            ('账号不存在', 'r25-no-such-account', self.password),
            ('登录标识存在歧义', self.account(24), self.password),
        ):
            label = f'TC-R25-C {description}'
            result = self.rbac_login(label, account, 401, 'LOGIN_FAILED', password)
            assert not result.get('accessToken'), label
            self.reject(label, account, 401, 'UNAUTHORIZED', password, message='账号或密码错误。')

    def verify_admission(self):
        """TC-R25-D 已有本地身份仍需应用启用及有效 LOGIN。"""
        for ident in (7, 11):
            self.verify_admission_denial(f'TC-R25-D 本地档案 {ident} 缺 LOGIN', ident)

        label = 'TC-R25-D 停用课程应用'
        with self.management_session(label) as admin:
            listing = self.request(f'{label} 核对夹具应用', self.rbac,
                                   '/api/systems/page?q=course-project-management', 200, token=admin)
            matches = [item for item in listing['data']['items'] if item['code'] == 'course-project-management']
            assert len(matches) == 1 and matches[0]['id'] == 2 and matches[0]['enabled'] is True, label
            path = f"/api/systems/{matches[0]['id']}"
            try:
                result = self.request(label, self.rbac, path, 200, 'PATCH', admin, {'enabled': False})
                assert result['data']['enabled'] is False, label
                for ident in (12, 18, 19):
                    self.verify_admission_denial(f'{label} 拒绝账号 {ident}', ident)
            finally:
                result = self.request(f'{label} 恢复应用', self.rbac, path, 200, 'PATCH', admin, {'enabled': True})
                assert result['data']['enabled'] is True, label
        with self.course_session(f'{label} 恢复后可登录', 18, teacher=18):
            pass

    def verify_role_independence(self):
        """TC-R25-E RBAC 角色编码、显示名和旧版选端字段均不改变本地端别。"""
        for ident, legacy_role, teacher, student, roles in (
            (20, 'student', 20, None, {'student'}),
            (21, 'teacher', None, 21, {'teacher'}),
            (12, 'teacher', None, None, {'teacher', 'student'}),
            (30, 'student', 30, 30, {'course-teacher-label', 'course-student-label'}),
        ):
            label = f'TC-R25-E 账号 {ident} 提交旧字段 {legacy_role}'
            with self.course_session(label, ident, teacher=teacher, student=student, legacy_role=legacy_role) as (_, user):
                assert set(user['roles']) == roles, label
        label = 'TC-R25-E 非法旧字段无法通过请求校验'
        result = self.course_login(label, self.account(18), self.password, 400, 'BAD_REQUEST', legacy_role='admin')
        assert not result.get('accessToken'), label

    def verify_other_subject_bindings(self):
        """TC-R25-F 同号旧档案归原主体，登录按已有绑定分流。"""
        for ident, teacher, student in (
            (14, None, None), (17, 14, None), (16, None, None), (28, None, 16),
            (22, 24, None), (29, 22, None),
        ):
            with self.course_session(f'TC-R25-F 核对绑定主体 {ident}', ident, teacher=teacher, student=student):
                pass

    def verify_unbound_rosters(self):
        """TC-R25-G 未绑定名单始终返回无端别，连续登录不写绑定。"""
        for ident, roster in ((13, '教师空串'), (15, '学生 NULL'), (32, '学生空串')):
            for attempt in (1, 2):
                with self.course_session(f'TC-R25-G {roster} 第 {attempt} 次登录', ident):
                    pass

    def verify_business_access(self):
        """TC-R25-H 登录会话按实际业务身份和已有课程权限授权。"""
        with self.course_session('TC-R25-H 有登录资格且无课程档案', 12) as (token, _):
            for path in ('/teacher/courses', '/me/courses', '/admin/courses'):
                self.request('TC-R25-H 无业务身份拒绝', self.course, path, 403, token=token, expected_code='FORBIDDEN')
        with self.course_session('TC-R25-H 已绑定普通教师', 18, teacher=18) as (token, _):
            courses = self.request('TC-R25-H 教师读取本人课程', self.course, '/teacher/courses', 200, token=token)
            assert any(item['id'] == 1 for item in courses['items'])
            self.request('TC-R25-H 普通教师不能读取全局目录', self.course, '/admin/courses', 403, token=token,
                         expected_code='FORBIDDEN')
        with self.course_session('TC-R25-H 已绑定学生', 19, student=19) as (token, _):
            self.request('TC-R25-H 学生读取已选课程的里程碑', self.course, '/courses/1/milestones', 200, token=token)
            self.request('TC-R25-H 学生不能读取无选课课程', self.course, '/courses/2/milestones', 403, token=token,
                         expected_code='FORBIDDEN')
        with self.course_session('TC-R25-H 已绑定课程管理员', 23, teacher=23) as (token, user):
            assert set(user['roles']) == {'course-admin', 'course-login-only'}
            self.request('TC-R25-H 管理能力允许全局目录', self.course, '/admin/courses', 200, token=token)

    def verify_admission_denial(self, label, ident):
        """核对 RBAC 准入拒绝与课程 HTTP 错误。"""
        account = self.account(ident)
        result = self.rbac_login(label, account, 403, 'APPLICATION_ACCESS_DENIED', self.password)
        assert not result.get('accessToken'), label
        self.reject(label, account, 403, 'FORBIDDEN', self.password)

    @contextmanager
    def course_session(self, label, ident, *, teacher=None, student=None, legacy_role=None, account=None):
        """验证登录及独立本人查询，结束后注销课程令牌。"""
        result = self.course_login(label, account or self.account(ident), self.password, legacy_role=legacy_role)
        token = result['accessToken']
        try:
            user = result['user']
            me = self.request(f'{label} 查询课程当前用户', self.course, '/me', 200, token=token)
            assert user == me, label
            assert str(user['userId']) == str(ident), label
            assert user.get('teacherId') == teacher and user.get('studentId') == student, label
            yield token, user
        finally:
            self.request(f'{label} 结束课程会话', self.rbac, '/auth/logout', 204, 'POST', token=token)
            self.request(f'{label} 已退出的令牌失效', self.course, '/me', 401, token=token, expected_code='UNAUTHORIZED')

    def reject(self, label, account, status, code, password, *, message=None):
        """失败响应不得包含访问令牌或课程用户上下文。"""
        result = self.course_login(label, account, password, status, code)
        assert not result.get('accessToken') and not result.get('user'), label
        if message is not None:
            assert result.get('message') == message, f'{label} 的课程提示应为“{message}”'

    def course_login(self, label, account, password, status=200, code=None, *, legacy_role=None):
        """请求课程统一入口，仅兼容用例附带旧 role 字段。"""
        body = {'account': account, 'password': password}
        if legacy_role is not None:
            body['role'] = legacy_role
        return self.request(f'{label} 课程统一登录', self.course, '/login', status, 'POST',
                            body=body, expected_code=code)

    def rbac_login(self, label, account, status, code, password):
        """直接检查 RBAC 应用准入结果。"""
        return self.request(f'{label} RBAC 准入', self.rbac, '/auth/login', status, 'POST',
                            body={'username': account, 'password': password, 'systems': ['course-project-management']},
                            expected_code=code)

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
