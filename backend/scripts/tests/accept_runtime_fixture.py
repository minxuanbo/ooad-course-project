"""验收工具的错库配置前置保护；不连接或模拟业务数据库行为。"""

import base64
import importlib.util
from pathlib import Path


SPEC = importlib.util.spec_from_file_location('t13_probe', Path(__file__).resolve().parents[1] / 'accept-runtime.py')
PROBE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PROBE)


class AcceptanceEnvironmentFixture:
    """部署遗留环境不能使Java绕过已经核实的私有MySQL实例。"""

    def environment(self):
        """提供无真实秘密的必要配置，在任何数据库接触前测试拒绝行为。"""
        return {'RBAC_CORE_DB_URL': 'jdbc:mysql://127.0.0.1:3321/rbac_core',
                'RBAC_CORE_DB_USER': 'unused', 'RBAC_CORE_DB_PASSWORD': 'unused',
                'RBAC_CORE_EMPLOYEE_PASSWORD': 'unused', 'RBAC_CORE_ADMIN_PASSWORD': 'unused',
                'RBAC_AUDIT_MONGO_URI': 'mongodb://127.0.0.1:27027/rbac_audit?replicaSet=rbac-audit&directConnection=true',
                'RBAC_PROTECTION_VERSION': 'unit',
                'RBAC_PROTECTION_AES_KEY': base64.b64encode(bytes(32)).decode('ascii'),
                'RBAC_PROTECTION_HMAC_KEY': base64.b64encode(bytes([1]) * 32).decode('ascii'),
                'RBAC_ACCEPTANCE_DATADIR': str(PROBE.LOCAL / 'unit-only-no-database')}
