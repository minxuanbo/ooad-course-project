#!/usr/bin/env python3
"""仅为两个独立空库生成虚构联调夹具，不连接数据库、不覆盖现有资料。"""
import argparse
import json
import os
from pathlib import Path
import re

from initialize_course_integration import operation_catalog_sql, permission_parents
from personnel_protection import PersonnelProtection
from ui_acceptance_fixture import FixtureProtection, FixtureUser, fixture_sql

ROOT = Path(__file__).resolve().parents[1]


def course_catalog():
    """从当前接入配置读取权限与真实API，校验结构而不写死旧阶段数量。"""
    catalog = json.loads((ROOT / 'integrations/course/catalog.json').read_text(encoding='utf-8'))
    codes, routes = catalog['display'], {code: [tuple(route) for route in entries] for code,entries in catalog['routes'].items()}
    assert len(codes) == len(set(codes)) and not set(codes).intersection(routes)
    assert (set(codes) | set(routes)).issubset(catalog['names'])
    assert all(entries and len(entries) == len(set(entries)) for entries in routes.values())
    assert all(method in {'GET', 'POST', 'PUT', 'PATCH', 'DELETE'} and path.startswith('/')
               for entries in routes.values() for method, path in entries)
    assert set(catalog['authorities']).issubset(routes), '全局权限必须映射实际路由'

    return codes, routes


def rbac_sql(*, r25=False, protection=None):
    """复用 RBAC 虚构根夹具，追加课程目录和明确授权。"""
    seed = FixtureProtection(protection or PersonnelProtection.from_runtime())
    base = fixture_sql(seed)
    statements = [base, "INSERT INTO systems(id,code,name,enabled) VALUES(2,'course-project-management','课程项目管理系统',1);",
                  seed.role(50, 'teacher', '课程教师资格', None, 'APPLICATION_PRESET', 2),
                  seed.role(51, 'course-admin', '课程管理员', None, 'APPLICATION_PRESET', 2),
                  seed.role(52, 'student', '课程学生资格', None, 'APPLICATION_PRESET', 2),
                  seed.link_roles((5,50),(6,50),(8,50),(8,51),(9,52),(10,52))]
    codes, routes = course_catalog()
    all_codes = codes + sorted(routes)
    ids = {code: 1000 + index for index, code in enumerate(all_codes)}
    titles = json.loads((ROOT / 'integrations/course/catalog.json').read_text(encoding='utf-8'))['names']
    configuration = json.loads((ROOT / 'integrations/course/initialization.json').read_text(encoding='utf-8'))
    parents = permission_parents(configuration, all_codes, routes)
    login = configuration['admissionPermission']
    menus = set(configuration['menuCodes']) | {login}
    for code in all_codes:
        ident = ids[code]
        parent = ids[parents[code]] if code in parents else 'NULL'
        kind = 'API' if code in routes else 'MENU' if code in menus else 'BUTTON'
        statements.append(f"INSERT INTO permissions VALUES({ident},2,{parent},'{code}','{titles[code]}','{kind}',1);")
        statements.append(seed.link_permissions((1, ident)))
        if code == login:
            statements.append(seed.link_permissions((50, ident), (52, ident)))
        else:
            statements.append(seed.link_permissions((51, ident)))
    next_api = 1000
    api_ids = {}
    for code, entries in sorted(routes.items()):
        for method, path in entries:
            route = (method, path)
            if route not in api_ids:
                api_ids[route] = next_api
                enabled = 1
                statements.append(f"INSERT INTO api_resources VALUES({next_api},2,'{method}','{path}',{enabled});")
                next_api += 1
            statements.append(f'INSERT INTO permission_apis VALUES({ids[code]},{api_ids[route]});')
    if r25:
        system = 'course-project-management'
        operations = json.loads((ROOT / 'integrations/course/operations.json').read_text(encoding='utf-8'))
        statements.extend(operation_catalog_sql('2', system, operations['operations'], login))
        login_id = ids[login]
        inherited_user = seed.users[18]
        statements.extend([
            seed.role(53, 'course-login-only', '课程通用登录资格', None, 'GLOBAL_CUSTOM'),
            seed.role(54, 'course-teacher-label', '课程教师资格', None, 'GLOBAL_CUSTOM'),
            seed.role(55, 'course-student-label', '课程学生资格', None, 'GLOBAL_CUSTOM'),
            seed.role(56, 'r25-login-source', '课程登录权限来源', None, 'GLOBAL_CUSTOM'),
            seed.role(57, 'r25-direct-login-only', '仅课程登录', None, 'GLOBAL_CUSTOM'),
            seed.link_permissions((56, login_id), (57, login_id), (54, login_id), (55, login_id)),
            'INSERT INTO role_inheritance(role_id,parent_role_id) VALUES(53,56);',
            seed.link_roles((7,51),(11,51),(12,50),(12,52),(13,50),(14,50),
                            (15,52),(16,52),(17,50),(18,53),(19,53),(20,52),(21,50),(22,50),(23,51),(23,53),
                            (24,50),(24,52),(25,50),(25,52),
                            (26,50),(27,52),(28,52),(29,50),(30,54),(30,55),(31,53),(32,52)),
            seed.insert_user(33, FixtureUser('ui-user-33', inherited_user.password_hash,
                                            '仅课程登录验收员工', inherited_user.department_id, None)),
            seed.link_roles((33,57)),
            seed.update_user(26, enabled=0),
            seed.update_user(27, enabled=0),
            seed.update_user(18, phone='13900000018'),
            seed.update_user(25, phone='ui-user-24'),
        ])
    statements.extend(seed.finish())
    return '\n'.join(statements) + '\n'


def teacher_sql(*, r25=False):
    """初始化老师自有表的虚构教学场景：教师、学生、个人/分组课程及两类里程碑。"""
    statements = ['START TRANSACTION;']
    audit = "'local-fixture',NOW(6),'local-fixture',NOW(6)"
    for ident in (5, 6, 7, 8):
        statements.append(f"INSERT INTO teacher(id,user_id,employee_no,name,title,department,creator,created_at,modifier,modi_at) VALUES({ident},'{ident}','ui-user-{ident:02}','联调虚构教师{ident}','教师','工程部',{audit});")
    for ident in (9, 10, 11):
        statements.append(f"INSERT INTO student(id,user_id,student_no,name,status,creator,created_at,modifier,modi_at) VALUES({ident},'{ident}','ui-user-{ident:02}','联调虚构学生{ident}','active',{audit});")
    if r25:
        # 非空旧绑定、空绑定和被另一档案占用的新主体都用互不干扰的档案。
        teachers = (
            (13, '', 'ui-user-13'), (14, '17', 'ui-user-14'), (18, '18', 'ui-user-18'),
            (20, '20', 'ui-user-20'), (22, '29', 'ui-user-22'), (23, '23', 'ui-user-23'),
            (24, '22', 'r25-occupied-teacher'), (25, 'r25-no-rbac-subject', 'r25-missing-teacher'),
            (26, '26', 'ui-user-26'), (30, '30', 'ui-user-30'), (31, '31', 'ui-user-31'),
            (33, '24', 'ui-user-24'),
        )
        students = (
            (15, 'NULL', 'ui-user-15'), (16, "'28'", 'ui-user-16'), (19, "'19'", 'ui-user-19'),
            (21, "'21'", 'ui-user-21'), (25, 'NULL', 'r25-missing-student'),
            (24, "'24'", 'ui-user-24'), (27, "'27'", 'ui-user-27'), (30, "'30'", 'ui-user-30'),
            (33, "'31'", 'ui-user-31'), (32, "''", 'ui-user-32'),
        )
        for ident, subject, account in teachers:
            statements.append(
                'INSERT INTO teacher(id,user_id,employee_no,name,creator,created_at,modifier,modi_at) '
                f"VALUES({ident},'{subject}','{account}','R25虚构教师{ident}',{audit});"
            )
        for ident, subject, account in students:
            statements.append(
                'INSERT INTO student(id,user_id,student_no,name,status,creator,created_at,modifier,modi_at) '
                f"VALUES({ident},{subject},'{account}','R25虚构学生{ident}','active',{audit});"
            )
    statements.append(f"INSERT INTO term(id,name,starts_on,ends_on,is_current,creator,created_at,modifier,modi_at) VALUES(1,'联调基准学期','2026-09-01','2027-01-31',1,{audit});")
    for ident,mode in ((1,'individual'),(2,'group')):
        statements.append(f"INSERT INTO course(id,term_id,code,name,description,work_mode,status,creator,created_at,modifier,modi_at) VALUES({ident},1,'LOCAL-RBAC-{ident:02}','联调{mode}课程','隔离库虚构教学场景','{mode}',3,{audit});")
        statements.append(f"INSERT INTO course_leader_assignment(course_id,teacher_id,creator,created_at,modifier,modi_at) VALUES({ident},5,{audit});")
        statements.append(f"INSERT INTO teaching_class(id,course_id,no,name,creator,created_at,modifier,modi_at) VALUES({ident},{ident},1,'联调教学班{ident}',{audit});")
        statements.append(f"INSERT INTO class_teacher_assignment(class_id,teacher_id,creator,created_at,modifier,modi_at) VALUES({ident},5,{audit});")
        if r25 and ident == 1:
            statements.append(f"INSERT INTO class_teacher_assignment(class_id,teacher_id,creator,created_at,modifier,modi_at) VALUES(1,18,{audit});")
        for student in (9, 10, 19) if r25 and ident == 1 else (9, 10):
            statements.append(f"INSERT INTO enrollment(class_id,student_id,course_id,source,creator,created_at,modifier,modi_at) VALUES({ident},{student},{ident},'manual',{audit});")
        for index,check in enumerate(('grading','oral'),1):
            milestone=(ident-1)*2+index
            statements.append(f"INSERT INTO milestone(id,course_id,name,description,due_at,mode,weight,scale,group_ratio,book_limit,cancel_before,done,creator,created_at,modifier,modi_at) VALUES({milestone},{ident},'联调{check}里程碑','可上传文本文件与预约口试','2027-01-01 00:00:00','{check}',50,100,{0 if mode=='individual' else 50},{'NULL' if check=='grading' else 100},{'NULL' if check=='grading' else 0},0,{audit});")
    statements.append(f"INSERT INTO course_grouping_rule(course_id,min_size,max_size,allow_cross_class,starts_at,formation_closes_at,creator,created_at,modifier,modi_at) VALUES(2,1,4,1,'2026-01-01','2027-01-01',{audit});")
    statements.append('COMMIT;')
    return '\n'.join(statements) + '\n'


def main():
    """只接受忽略目录下的新文件，生成SQL需要显式提供虚构账号口令。"""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output-dir', required=True, type=Path)
    parser.add_argument('--r25', action='store_true', help='附加 R25 登录和绑定专用虚构名单')
    args = parser.parse_args()
    target = args.output_dir.resolve()
    if not target.is_relative_to((ROOT / '.local').resolve()):
        raise ValueError('输出必须位于项目.local目录')
    if not os.environ.get('UI_FIXTURE_PASSWORD'):
        raise ValueError('请通过UI_FIXTURE_PASSWORD提供联调口令')
    target.mkdir(parents=True, exist_ok=True)
    for name, content in [('rbac-fixture.sql', rbac_sql(r25=args.r25)),
                          ('course-fixture.sql', teacher_sql(r25=args.r25))]:
        with (target / name).open('x', encoding='utf-8') as stream:
            stream.write(content)
    print('已生成两库夹具；没有连接数据库，没有修改老师源码。')


if __name__ == '__main__':
    main()
