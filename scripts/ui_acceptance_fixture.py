#!/usr/bin/env python3
"""仅生成浏览器验收SQL；不连接数据库，不创建、删除或重置现有库。"""
from dataclasses import dataclass, replace
from pathlib import Path
import argparse
import os
import re
import bcrypt

from initialize_course_integration import sql_text
from personnel_protection import PersonnelProtection

ROOT = Path(__file__).resolve().parents[1]


@dataclass(frozen=True)
class FixtureUser:
    username: str
    password_hash: str
    name: str
    department_id: int
    position: str | None = '虚构验收岗位'
    phone: str | None = None
    enabled: int = 1


class FixtureProtection:
    """只为虚构夹具计算最终授权集合签名，SQL 仍由一个事务执行。"""
    def __init__(self, protection):
        self.protection = protection
        self.users = {}
        self.roles = {}
        self.user_roles = {}
        self.role_permissions = {}

    def role(self, ident, code, name, level, role_type, application=None):
        self.roles[ident] = code
        self.role_permissions[ident] = set()
        sig = self.protection.sign('role-permissions', code, ())
        return ('INSERT INTO roles(id,code,name,enabled,management_level,role_type,application_id,'
                'permissions_signature) VALUES('
                f"{ident},'{code}','{name}',1,{level if level is not None else 'NULL'},"
                f"'{role_type}',{application if application is not None else 'NULL'},{sql_text(sig)});"
                )

    def insert_user(self, ident, user):
        self.users[ident] = user
        self.user_roles[ident] = set()
        name = self.protection.encrypt('personnel-name', user.name)
        signature = self.protection.sign('user-roles', user.username, ())
        return ('INSERT INTO users(id,username,password_hash,name,position,department_id,phone,'
                'phone_lookup,enabled,info_signature,roles_signature) VALUES('
                + ','.join((str(ident), sql_text(user.username), sql_text(user.password_hash), sql_text(name),
                            'NULL' if user.position is None else sql_text(user.position),
                            str(user.department_id), *self.user_values(user),
                            sql_text(signature))) + ');')

    def update_user(self, ident, **changes):
        user = self.users[ident] = replace(self.users[ident], **changes)
        assignments = ','.join(key + '=' + value for key, value in zip(
            ('phone', 'phone_lookup', 'enabled', 'info_signature'), self.user_values(user), strict=True))
        return f'UPDATE users SET {assignments} WHERE id={ident};'

    def user_values(self, user):
        """保持可逆列、精确索引及人员签名从同一份虚构资料计算。"""
        phone = self.protection.encrypt('personnel-phone', user.phone)
        lookup = self.protection.phone_index(user.phone)
        signature = self.protection.sign('user-info', user.username,
            (user.password_hash, user.name, user.phone, lookup, user.position,
             str(user.department_id), str(user.enabled)))
        return ('NULL' if phone is None else sql_text(phone),
                'NULL' if lookup is None else sql_text(lookup), str(user.enabled), sql_text(signature))

    def link_roles(self, *entries):
        for user, role in entries:
            self.user_roles[user].add(role)
        return self.links_sql('user_roles', entries)

    def link_permissions(self, *entries):
        for role, permission in entries:
            self.role_permissions[role].add(permission)
        return self.links_sql('role_permissions', entries)

    @staticmethod
    def links_sql(table, entries):
        values = ','.join(f'({first},{second})' for first, second in entries)
        return f'INSERT INTO {table} VALUES{values};'

    def finish(self):
        """按完整最终集合签名，让授权关系与签名一起提交。"""
        statements = []
        for user_id, members in self.user_roles.items():
            if members:
                owner = self.users[user_id].username
                signature = self.protection.sign('user-roles', owner, tuple(map(str, sorted(members))))
                statements.append(f'UPDATE users SET roles_signature={sql_text(signature)} WHERE id={user_id};')
        for role_id, members in self.role_permissions.items():
            if members:
                owner = self.roles[role_id]
                signature = self.protection.sign('role-permissions', owner, tuple(map(str, sorted(members))))
                statements.append(f'UPDATE roles SET permissions_signature={sql_text(signature)} WHERE id={role_id};')
        return statements + ['COMMIT;']


def fixture_menu_catalog(source):
    """读取与正式初始化相同的菜单名和页面读取路由，使用独立的演示编号段。"""
    menus = re.findall(r'menus\.put\("([^"]+)", "([^"]+)"\)', source)
    menu_ids = {code: index for index, (code, _) in enumerate(menus, 201)}
    mapping = source.split('menuRoutes() {', 1)[1].split(');', 1)[0]
    routes = {}
    for code, body in re.findall(r'"(rbac[^"]+)",\s*List\.of\((.*?)\)\)', mapping, re.S):
        routes[code] = re.findall(r'route\("GET", "([^"]+)"', body)
    if (len(menu_ids) != 7 or routes.keys() != menu_ids.keys() or not all(routes.values())
            or sum(map(len, routes.values())) != 13):
        raise ValueError('RBAC 演示菜单与正式目录不匹配')
    return dict(menus), menu_ids, routes


def fixture_parent(code):
    """沿用 RbacCatalog.parentCode 的业务分组，部门树用于人员筛选。"""
    if code.startswith('rbac.roles.constraints.'):
        return 'rbac.roles.constraints.menu'
    if code == 'rbac.departments.tree.read' or code.startswith('rbac.users.'):
        return 'rbac.workspace'
    if code.startswith(('rbac.apis.', 'rbac.resources.')):
        return 'rbac.resources.menu'
    return '.'.join(code.split('.')[:2]) + '.menu'


def fixture_sql(seed=None):
    """生成固定ID虚构夹具，主键冲突使误用非空库失败，不清理已有数据。"""
    standalone = seed is None
    if standalone:
        seed = FixtureProtection(PersonnelProtection.from_runtime())
    source = (ROOT/'backend/src/main/java/com/municipal/rbaccore/service/port/security/RbacCatalog.java').read_text(encoding='utf-8')
    login_code, = re.findall(r'public static final String LOGIN_CODE = "([^"]+)";', source)
    source = re.sub(r'(Map\.entry\(\s*|definitions\.put\(\s*)LOGIN_CODE\b',
                    lambda match: match[1] + f'"{login_code}"', source)
    names = dict(re.findall(r'Map.entry\(\s*"(rbac[^"]+)",\s*"([^"]+)"', source))
    entries = re.findall(r'definitions\.put\(\s*"([^"]+)",(.*?)\);', source, re.S)
    statements = ['START TRANSACTION;']
    statements += [
        "INSERT INTO departments(id,code,name,parent_id,type) VALUES "
        "(1,'ui-root','验收总公司',NULL,'HEADQUARTERS'),(2,'ui-engineering','工程部',1,'DEPARTMENT'),"
        "(3,'ui-project','道路项目',2,'PROJECT'),(4,'ui-finance','财务部',1,'DEPARTMENT');",
        "INSERT INTO import_sources(source_type,source_key,source_json,department_id) "
        "VALUES('ORGANIZATION','总公司'," + sql_text(seed.protection.encrypt('personnel-source', '[]')) + ",1);",
        "INSERT INTO systems(id,code,name,enabled) VALUES(1,'rbac','权限管理系统',1);",
        seed.role(1, 'system-admin', '系统管理员', 5, 'SYSTEM_BUILTIN'),
        seed.role(2, 'department-manager', '部门经理', 3, 'SYSTEM_BUILTIN'),
        seed.role(3, 'project-manager', '项目经理', 2, 'SYSTEM_BUILTIN'),
        seed.role(4, 'employee', '普通员工', 1, 'SYSTEM_BUILTIN'),
    ]
    menus, menu_ids, menu_routes = fixture_menu_catalog(source)
    for code, ident in menu_ids.items():
        statements.append(f"INSERT INTO permissions VALUES({ident},1,NULL,'{code}','{menus[code]}','MENU',1);")
        statements.append(seed.link_permissions((1, ident)))
    api_id = 0
    reads = {}
    for permission_id, (code, definition) in enumerate(entries, 1):
        parent = 'NULL' if code == login_code else menu_ids[fixture_parent(code)]
        kind = 'MENU' if code == login_code else 'BUTTON'
        statements.append(f"INSERT INTO permissions VALUES({permission_id},1,{parent},'{code}','{names[code]}','{kind}',1);")
        statements.append(seed.link_permissions((1, permission_id)))
        personnel_code = code.startswith(('rbac.users.', 'rbac.departments.'))
        personnel_read = code in {'rbac.login', 'rbac.roles.read', 'rbac.roles.permissions.read'}
        if code == 'rbac.users.permissions.read':
            # 两个有人员菜单的局部角色分别验证详情授权与缺授权。
            statements.append(seed.link_permissions((2, permission_id)))
        elif (personnel_code or personnel_read) and code not in {'rbac.users.create', 'rbac.users.profile.write', 'rbac.users.import'}:
            statements.append(seed.link_permissions((2, permission_id), (3, permission_id)))
        definition = definition.replace('LOGIN_ROUTE', 'route("POST", "/api/auth/login")')
        for method,path in re.findall(r'route\("([^"]+)", "([^"]+)"\)',definition):
            api_id += 1
            if method == 'GET':
                reads[path] = api_id
            statements += [f"INSERT INTO api_resources VALUES({api_id},1,'{method}','{path}',1);",f"INSERT INTO permission_apis VALUES({permission_id},{api_id});"]
    assert len(entries) == 45 and api_id == 47
    for code, paths in menu_routes.items():
        for path in paths:
            statements.append(f"INSERT INTO permission_apis VALUES({menu_ids[code]},{reads[path]});")
    password = os.environ['UI_FIXTURE_PASSWORD'].encode('utf-8')
    if not 1 <= len(password) <= 72:
        raise ValueError('验收口令须为1至72字节')
    for ident in range(1,33):
        password_hash = bcrypt.hashpw(password, bcrypt.gensalt(rounds=10)).decode()
        username = {1:'ui-admin',2:'ui-manager',3:'ui-peer',4:'ui-project'}.get(ident,f'ui-user-{ident:02}')
        name = {1:'验收管理员',2:'验收部门经理',3:'验收同级经理',4:'验收项目经理'}.get(ident,f'验收员工{ident:02}')
        department = 1 if ident==1 else 3 if ident==4 else 2
        role = 1 if ident==1 else 2 if ident in (2,3) else 3 if ident==4 else 4
        statements.append(seed.insert_user(ident, FixtureUser(username, password_hash, name, department)))
        statements.append(seed.link_roles((ident, role)))
    for ident in range(5,36):
        statements.append(seed.role(ident, f'ui-extra-{ident:02}', f'验收空角色{ident:02}',
                                    None, 'GLOBAL_CUSTOM'))
    statements += [
        "INSERT INTO permissions VALUES(100,1,NULL,'ui.fixture.permission','验收独立权限','BUTTON',1);",
        "INSERT INTO api_resources VALUES(100,1,'GET','/api/ui-fixture',1);",
        "INSERT INTO permissions VALUES(101,1,NULL,'ui.fixture.parent','验收父菜单','MENU',1);",
    ]
    if standalone:
        statements.extend(seed.finish())
    return '\n'.join(statements) + '\n'


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    # 固定在忽略目录，生成的口令哈希与原始夹具不进入版本库。
    output = args.output.resolve()
    if not output.is_relative_to((ROOT / '.local').resolve()):
        raise ValueError('输出必须位于项目.local目录')
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open('x', encoding='utf-8') as target:
        target.write(fixture_sql())
    print('已生成独立验收夹具SQL；未连接或修改数据库。')
