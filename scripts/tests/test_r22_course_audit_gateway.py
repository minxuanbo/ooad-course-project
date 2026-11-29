"""R22 本地外部审计支撑必须持久、幂等、隔离，不能伪造写入成功。"""
import importlib.util
from pathlib import Path
import unittest

path = Path(__file__).resolve().parents[2] / 'integrations/course/local_identity_gateway.py'
spec = importlib.util.spec_from_file_location('local_identity_gateway', path)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class R22CoarsePermissionTest(unittest.TestCase):

    """删除多路由权限的部分映射后，不能继续用相同短码执行未映射操作。"""

    def test_tc_r22_partial_mapping_fails_closed_without_backend_course_constants(self):
        catalog={'routes': {'TCM': [['PUT','/current-term'],['DELETE','/current-term']]}}
        identity={'roles':['teacher'],'permissions':['LOGIN','MTR','TCM'],
                  'permissionApis': {'TCM':[{'method':'PUT','path':'/current-term'}]}}
        result=module.project_identity(identity,catalog)
        self.assertEqual(['LOGIN','MTR'],result['permissions'])
        identity['permissionApis']['TCM'].append({'method':'DELETE','path':'/current-term'})
        self.assertIn('TCM',module.project_identity(identity,catalog)['permissions'])


if __name__ == '__main__':
    unittest.main()
