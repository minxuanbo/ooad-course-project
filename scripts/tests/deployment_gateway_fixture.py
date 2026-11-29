"""独立部署接入：协议透明、即时失权、隔离及真实MySQL持久审计。"""
import io
import json
import os
from pathlib import Path
import sys
from urllib.error import URLError
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from integrations.course.deployment_gateway import Gateway
from integrations.course.deployment_store import MysqlAuditStore
import pymysql


class GatewayFixture:
    """HTTP契约桩仅用于测试依赖，不替代真实双系统验收。"""

    def setUp(self):
        self.identity = {'subject': '8', 'system': 'course-project-management', 'roles': ['teacher'],
                         'permissions': ['LOGIN', 'TCM'],
                         'permissionApis': {'TCM': [{'method': 'PUT', 'path': '/current-term'}]}}
        self.calls = []
        self.failure = False
        def upstream(path, method='GET', token=None, body=None):
            self.calls.append((method, path))
            if self.failure:
                raise URLError('dependency down')
            if path == '/auth/logout':
                return 204, None
            if not token:
                return 401, {'code': 'AUTH_REQUIRED'}
            if path == '/auth/me':
                return 200, self.identity
            return 200, {'items': [], 'page': 1, 'pageSize': 20, 'total': 0}
        catalog = {'system': 'course-project-management',
                   'routes': {'TCM': [['PUT', '/current-term'], ['DELETE', '/current-term']]}}
        self.app = Gateway(upstream, None, catalog, ['http://course.test'])

    def request(self, path, method='GET', token='Bearer private-token', origin=None, raw=b''):
        """通过WSGI边界读取实际状态、头和字节，不直接调用授权内部方法。"""
        result = {}
        def start(status, headers):
            result.update(status=int(status.split()[0]), headers=dict(headers))
        env = {'REQUEST_METHOD': method, 'PATH_INFO': path, 'QUERY_STRING': '',
               'wsgi.input': io.BytesIO(raw), 'CONTENT_LENGTH': str(len(raw))}
        if token is not None:
            env['HTTP_AUTHORIZATION'] = token
        if origin:
            env['HTTP_ORIGIN'] = origin
        result['raw'] = b''.join(self.app(env, start))
        result['body'] = json.loads(result['raw']) if result['raw'] else None
        return result


class MysqlAuditFixture:
    """使用真实MySQL核查并发幂等、重建服务后回读、应用分区与数据库分页。"""

    def setUp(self):
        config = json.loads(Path(os.environ['DEPLOY_TEST_DB_FILE']).read_text(encoding='utf-8-sig'))
        def connect():
            return pymysql.connect(host='127.0.0.1', port=config['port'], user=config['user'],
                                   password=config['password'], database='course_audit',
                                   charset='utf8mb4', cursorclass=pymysql.cursors.DictCursor)
        self.connect = connect
        self.store = MysqlAuditStore(connect, connect)
        self.system = 'r34-' + uuid.uuid4().hex
        self.actor = {'id': 8, 'name': '隔离测试操作者', 'roles': ['teacher'], 'deleted': False}
        self.body = {'requestId': 'same-request', 'type': 'course_changed', 'objectType': 'course',
                     'objectId': 'cpm-course-1', 'target': '修改课程', 'before': {}, 'after': {'name': '测试'}}

    def tearDown(self):
        """仅删除本测试生成的随机应用分区，不清理其他记录。"""
        connection = self.connect()
        try:
            with connection.cursor() as cursor:
                cursor.execute('DELETE FROM audit_events WHERE app_code=%s', (self.system,))
            connection.commit()
        finally:
            connection.close()
