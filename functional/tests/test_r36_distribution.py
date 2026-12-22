"""TC-R36 构建后核对两个实际发布包，防止 Maven 隐式编译另一套业务。"""
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "BOOT-INF/classes/com/municipal/rbaccore/"


def contents(directory, name):
    with ZipFile(ROOT / directory / "target" / name) as jar:
        return jar.namelist(), jar.read("META-INF/MANIFEST.MF").decode()


class DistributionTest(unittest.TestCase):
    def test_r36_independent_release(self):
        entries, manifest = contents("functional/backend", "rbac-functional-0.1.0.jar")
        self.assertIn("Start-Class: com.municipal.rbaccore.bootstrap.FunctionalApplication", manifest)
        for name in ("BootstrapAuthorizationCommand", "ImportCommand"):
            self.assertIn(PACKAGE + "bootstrap/" + name + ".class", entries)
        self.assertIn(PACKAGE + "service/functional/core/RoleAssignments.class", entries)
        for name in entries:
            self.assertNotRegex(name, r"/(structured|ddd|fullpower|reactive)/|/rbac0-|/spring-webflux-|/[^/]*r2dbc-")

    def test_r36_primary_release(self):
        entries, manifest = contents("backend", "rbac0-0.1.0.jar")
        self.assertIn("Start-Class: com.municipal.rbaccore.bootstrap.RbacApplication", manifest)
        for style in ("structured", "ddd", "fullpower"):
            self.assertTrue(any(name.startswith(PACKAGE + "service/" + style + "/") for name in entries))
        self.assertFalse(any("/functional/" in name or "/rbac-functional-" in name for name in entries))
