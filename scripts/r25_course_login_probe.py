"""通过真实课程入口与 RBAC 接口核对 R25，使用一次性隔离夹具。"""

from contextlib import contextmanager


class CourseLoginProbe:
    """核对课程名单、应用准入、入口角色和已提交的课程身份关联。"""

    def __init__(self, verification, course_strategy):
        self.request = verification.request
        self.password = verification.password
        self.rbac = verification.rbac
        self.course = verification.course
        self.course_strategy = course_strategy

    def run(self):
        """仅操作专用 R25 虚构数据，结束时恢复课程应用启用状态。"""
        self.verify_role_mismatches()
        self.verify_bound_logins()
        self.verify_missing_rosters()
        self.verify_credentials()
        self.verify_admission()
        self.verify_ineffective_roles()
        self.verify_existing_binding_conflicts()
        self.verify_first_bindings()
        self.verify_administrator()

    def verify_bound_logins(self):
        """TC-R25-A 两个入口分别返回其已有档案和 RBAC 主体。"""
        for ident, role in ((5, 'teacher'), (9, 'student')):
            self.verify_login(f'TC-R25-A {role} 已绑定登录', self.account(ident), role, ident, ident)

    def verify_missing_rosters(self):
        """TC-R25-B 已可通过 RBAC 的编号在错误或缺失的课程名单中拒绝。"""
        for ident, role in ((9, 'teacher'), (5, 'student'), (12, 'teacher'), (12, 'student')):
            label = f'TC-R25-B {role} 入口无账号 {ident} 的档案'
            account = self.account(ident)
            with self.rbac_session(label, account):
                self.reject(label, account, role, 404, 'LOGIN_ACCOUNT_NOT_FOUND')

    def verify_credentials(self):
        """TC-R25-C 错误口令、停用、不存在和标识歧义均无会话。"""
        bad_password = self.password + '!' if len(self.password.encode('utf-8')) < 72 else 'wrong-r25-password'
        for role, normal, disabled in (('teacher', 5, 26), ('student', 9, 27)):
            for scenario, account, password in (
                ('密码错误', self.account(normal), bad_password),
                ('RBAC 账号停用', self.account(disabled), self.password),
                ('RBAC 账号不存在', f'r25-missing-{role}', self.password),
                ('工号与另一账号手机号冲突', self.account(24), self.password),
            ):
                label = f'TC-R25-C {role} {scenario}'
                result = self.rbac_login(label, account, 401, 'LOGIN_FAILED', password)
                assert not result.get('accessToken'), label
                self.reject(label, account, role, 401, 'UNAUTHORIZED', password, message='账号或密码错误。')

    def verify_admission(self):
        """TC-R25-D 单独核对未授 LOGIN 和应用停用，再通过管理入口恢复。"""
        for ident, role in ((7, 'teacher'), (11, 'student')):
            self.verify_admission_denial(f'TC-R25-D {role} 有业务授权但缺 LOGIN', self.account(ident), role)

        label = 'TC-R25-D 课程应用停用'
        with self.management_session(label) as admin:
            listing = self.request(f'{label} 核对夹具应用', self.rbac,
                                   '/api/systems/page?q=course-project-management', 200, token=admin)
            matches = [item for item in listing['data']['items'] if item['code'] == 'course-project-management']
            assert len(matches) == 1 and matches[0]['id'] == 2 and matches[0]['enabled'] is True, label
            system_path = f"/api/systems/{matches[0]['id']}"
            try:
                result = self.request(label, self.rbac, system_path, 200, 'PATCH', admin, {'enabled': False})
                assert result['data']['enabled'] is False, label
                for ident, role in ((5, 'teacher'), (9, 'student')):
                    self.verify_admission_denial(f'{label} 拒绝 {role}', self.account(ident), role)
            finally:
                result = self.request(f'{label} 恢复启用', self.rbac, system_path, 200,
                                      'PATCH', admin, {'enabled': True})
                assert result['data']['enabled'] is True, label

    def verify_role_mismatches(self):
        """TC-R25-E 仅有通用角色或仅有对方入口角色均可通过 RBAC 准入但被课程拒绝。"""
        for ident, entrance, granted in (
            (18, 'teacher', 'course-login-only'), (19, 'student', 'course-login-only'),
            (20, 'teacher', 'student'), (21, 'student', 'teacher'),
        ):
            self.verify_role_denial(f'TC-R25-E {entrance} 入口仅有 {granted} 角色',
                                    self.account(ident), entrance, {granted})

    def verify_ineffective_roles(self):
        """TC-R25-E 同名角色、停用角色及未贡献有效权限的角色都不能作为业务入口凭据。"""
        label = 'TC-R25-E 验证角色编码及生效条件'
        with self.management_session(label) as admin:
            listing = self.request(f'{label} 查询角色定义', self.rbac, '/api/roles?size=100', 200, token=admin)
            roles = {item['code']: item for item in listing['data']['items']}
            same_labels = {'course-teacher-label', 'course-student-label'}
            for role, other, ident in (('teacher', 'student', 50), ('student', 'teacher', 52)):
                entry = f'TC-R25-E {role}'
                original_role = roles[role]
                same_label = roles[f'course-{role}-label']
                assert original_role['id'] == ident and original_role['enabled'], entry
                assert original_role['name'] == same_label['name'], entry
                self.verify_role_denial(f'{entry} 角色同名但编码不同', self.account(30), role, same_labels)
                self.verify_ineffective_role(entry, admin, role, other, ident)

    def verify_ineffective_role(self, label, admin, role, other, ident):
        """保留独立 LOGIN 授权，在每次角色变更后恢复原配置。"""
        account = self.account(31)
        absent_role = {other, 'course-login-only'}
        role_path = f'/api/roles/{ident}'
        permissions_path = f'{role_path}/permissions'
        result = self.request(f'{label} 保存原直接权限', self.rbac, permissions_path, 200, token=admin)
        original_ids = result['data']['ids']
        assert original_ids, label
        try:
            self.request(f'{label} 停用入口角色', self.rbac, role_path, 200, 'PATCH', admin, {'enabled': False})
            self.verify_role_denial(f'{label} 已分配但角色停用', account, role, absent_role)
        finally:
            self.request(f'{label} 恢复角色启用', self.rbac, role_path, 200, 'PATCH', admin, {'enabled': True})
        try:
            self.request(f'{label} 撤回角色的全部直接权限', self.rbac, permissions_path, 200,
                         'PUT', admin, {'ids': []})
            self.verify_role_denial(f'{label} 已启用但未贡献有效权限', account, role, absent_role)
        finally:
            self.request(f'{label} 恢复原直接权限', self.rbac, permissions_path, 200,
                         'PUT', admin, {'ids': original_ids})

    def verify_existing_binding_conflicts(self):
        """TC-R25-F 教师可换到空闲主体，唯一约束及学生规则各自保护已有关系。"""
        label = 'TC-R25-F teacher 改绑至空闲主体'
        with self.rbac_session(label, self.account(17)) as old_token:
            self.verify_profile(f'{label} 原关联', old_token, 'teacher', 14, 17, self.account(14))
            self.verify_login(label, self.account(14), 'teacher', 14, 14)
            self.request(f'{label} 原主体失去关联', self.course, '/me', 403, token=old_token,
                         expected_code='FORBIDDEN')

        label = 'TC-R25-F teacher 新主体已被其他档案占用'
        with self.rbac_session(label, self.account(29)) as old_token:
            self.verify_profile(f'{label} 原关联', old_token, 'teacher', 22, 29, self.account(22))
            status, code = (409, 'TEACHER_ALREADY_EXISTS') if self.course_strategy == 'ddd' else (500, 'DATABASE_ERROR')
            self.reject(label, self.account(22), 'teacher', status, code)
            self.verify_profile(f'{label} 原关联保留', old_token, 'teacher', 22, 29, self.account(22))
            with self.rbac_session(label, self.account(22)) as occupied_token:
                self.verify_profile(f'{label} 目标主体仍属原档案', occupied_token,
                                    'teacher', 24, 22, 'r25-occupied-teacher')

        label = 'TC-R25-F student 拒绝改绑'
        with self.rbac_session(label, self.account(28)) as old_token:
            self.verify_profile(f'{label} 原关联', old_token, 'student', 16, 28, self.account(16))
            self.reject(label, self.account(16), 'student', 401, 'UNAUTHORIZED',
                        message='学号与统一身份账号不匹配。')
            self.verify_profile(f'{label} 原关联保留', old_token, 'student', 16, 28, self.account(16))
            with self.rbac_session(label, self.account(16)) as new_token:
                self.request(f'{label} 新主体仍无关联', self.course, '/me', 403, token=new_token,
                             expected_code='FORBIDDEN')

    def verify_first_bindings(self):
        """TC-R25-G 绑定提交后可读取本地档案，重复登录沿用同一档案。"""
        for ident, role in ((13, 'teacher'), (15, 'student'), (32, 'student')):
            account = self.account(ident)
            label = f'TC-R25-G {role} 档案 {ident}'
            with self.rbac_session(label, account) as token:
                self.request(f'{label} 首次登录前没有关联', self.course, '/me', 403, token=token,
                             expected_code='FORBIDDEN')
            for action in ('首次登录建立绑定', '再次登录沿用绑定'):
                self.verify_login(f'{label} {action}', account, role, ident, ident)

    def verify_administrator(self):
        """TC-R25-H 课程管理员经教师入口登录，课程管理能力继续由课程操作判定。"""
        self.verify_role_denial('TC-R25-H 课程管理员有 LOGIN 仍缺 teacher 角色',
                                self.account(23), 'teacher', {'course-admin', 'course-login-only'})
        for ident, expected_roles, status in ((8, {'teacher', 'course-admin'}, 200), (5, {'teacher'}, 403)):
            label = f'TC-R25-H 课程管理入口账号 {ident}'
            account = self.account(ident)
            result = self.course_login(label, account, 'teacher')
            token = result['accessToken']
            try:
                self.assert_profile(result['user'], 'teacher', ident, ident, account, label)
                assert set(result['user']['roles']) == expected_roles, label
                self.request(f'{label} 读取全局课程', self.course, '/admin/courses', status, token=token,
                             expected_code='FORBIDDEN' if status == 403 else None)
            finally:
                self.logout(label, token)

    def verify_admission_denial(self, label, account, role):
        """同时核对准入拒绝源头和课程端对应的对外响应。"""
        result = self.rbac_login(label, account, 403, 'APPLICATION_ACCESS_DENIED')
        assert not result.get('accessToken'), label
        self.reject(label, account, role, 403, 'FORBIDDEN')

    def verify_role_denial(self, label, account, role, expected_roles):
        """用成功签发的 RBAC 会话核对实际的角色编码与 LOGIN。"""
        with self.rbac_session(label, account) as token:
            identity = self.request(f'{label} 查询 RBAC 当前身份', self.rbac, '/auth/me', 200, token=token)
            assert set(identity['roles']) == expected_roles and 'LOGIN' in identity['permissions'], label
        self.reject(label, account, role, 401, 'UNAUTHORIZED', message='统一身份角色与登录入口不匹配。')

    def verify_login(self, label, account, role, profile, subject):
        """分别验证登录响应与独立查询读回的课程档案。"""
        result = self.course_login(label, account, role)
        token = result['accessToken']
        try:
            self.assert_profile(result['user'], role, profile, subject, account, label)
            self.verify_profile(f'{label} 查询已提交档案', token, role, profile, subject, account)
        finally:
            self.logout(label, token)

    def verify_profile(self, label, token, role, profile, subject, account):
        """按 RBAC 主体通过课程查询接口读取数据库中的实际关联。"""
        result = self.request(label, self.course, '/me', 200, token=token)
        self.assert_profile(result, role, profile, subject, account, label)

    @staticmethod
    def assert_profile(result, role, profile, subject, account, label):
        """分开比较课程表主键、RBAC 主体和教师工号或学生学号。"""
        other = 'student' if role == 'teacher' else 'teacher'
        assert result[f'{role}Id'] == profile and result.get(f'{other}Id') is None, label
        assert str(result['userId']) == str(subject) and result['number'] == account, label
        assert role in result['roles'], label

    def reject(self, label, account, role, status, code, password=None, *, message=None):
        """课程失败响应不得返回访问令牌或登录主体。"""
        result = self.course_login(label, account, role, status, code, password)
        assert not result.get('accessToken') and not result.get('user'), label
        if message is not None:
            assert result.get('message') == message, f'{label} 的课程提示应为“{message}”'

    def course_login(self, label, account, role, status=200, code=None, password=None):
        """按给定的业务入口提交课程登录请求。"""
        return self.request(f'{label} 课程登录', self.course, '/login', status, 'POST',
                            body={'account': account, 'password': self.password if password is None else password,
                                  'role': role}, expected_code=code)

    def rbac_login(self, label, account, status=200, code=None, password=None):
        """直接调用统一身份接口，独立验证课程应用准入。"""
        return self.request(f'{label} RBAC 准入', self.rbac, '/auth/login', status, 'POST',
                            body={'username': account, 'password': self.password if password is None else password,
                                  'systems': ['course-project-management']}, expected_code=code)

    @contextmanager
    def rbac_session(self, label, account):
        """获取并撤销脚本已取得的外部应用会话。"""
        token = self.rbac_login(label, account)['accessToken']
        try:
            yield token
        finally:
            self.logout(label, token)

    def logout(self, label, token):
        """退出当前外部应用会话。"""
        self.request(f'{label} 结束夹具会话', self.rbac, '/auth/logout', 204, 'POST', token=token)

    @contextmanager
    def management_session(self, label):
        """使用独立、退出后失效的夹具管理会话。"""
        result = self.request(f'{label} 取得夹具管理会话', self.rbac, '/api/auth/login', 200, 'POST',
                              body={'account': 'ui-admin', 'password': self.password})
        token = result['data']['token']
        try:
            yield token
        finally:
            self.request(f'{label} 结束管理会话', self.rbac, '/api/auth/logout', 200, 'POST', token=token)

    @staticmethod
    def account(ident):
        """返回基础夹具中的虚构账号。"""
        return f'ui-user-{ident:02}'
