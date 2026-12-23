"""TC-R44 检查 Swarm 交付边界，无需连接 Docker 或真实数据。"""
from pathlib import Path
import unittest

import yaml

ROOT = Path(__file__).resolve().parents[2]
FP = ROOT / "functional"


class StackTest(unittest.TestCase):
    def test_r44_isolated_entry(self):
        config = yaml.safe_load((FP / "deploy/stack.yml").read_text(encoding="utf8"))
        self.assertEqual({"functional-api", "functional-ui"}, set(config["services"]))
        api = config["services"]["functional-api"]
        self.assertNotIn("ports", api)
        self.assertEqual(1, api["deploy"]["replicas"])
        self.assertEqual("stop-first", api["deploy"]["update_config"]["order"])
        self.assertNotIn("APP_BACKEND_STRATEGY", api["environment"])
        self.assertEqual("8083", api["environment"]["MANAGEMENT_SERVER_PORT"])
        ui = config["services"]["functional-ui"]
        self.assertEqual(8089, ui["ports"][0]["published"])
        nginx = (FP / "deploy/nginx.conf").read_text(encoding="utf8")
        self.assertIn("functional-api:8082", nginx)
        self.assertNotIn("rbac-backend", nginx)
        self.assertNotIn("8083", nginx)

    def test_r44_shared_data(self):
        config = yaml.safe_load((FP / "deploy/stack.yml").read_text(encoding="utf8"))
        primary = yaml.safe_load((ROOT / "deploy/stack.yml").read_text(encoding="utf8"))
        api = config["services"]["functional-api"]
        original = primary["services"]["rbac-backend"]
        for key in ("RBAC_CORE_DB_URL", "RBAC_CORE_DB_USER", "RBAC_PROTECTION_VERSION",
                    "REDIS_HOST", "REDIS_PORT", "APP_CACHE_NAMESPACE"):
            self.assertEqual(original["environment"][key], api["environment"][key])
        self.assertEqual(original["networks"], api["networks"])
        self.assertEqual(original["secrets"], api["secrets"])
        for secret in api["secrets"]:
            key = secret["source"]
            self.assertEqual(primary["secrets"][key], config["secrets"][key])
        self.assertNotIn("volumes", config)

    def test_r44_build_context(self):
        dockerfile = (FP / "Dockerfile").read_text(encoding="utf8")
        self.assertIn("functional/backend/pom.xml", dockerfile)
        self.assertNotIn("COPY backend/pom.xml", dockerfile)
        self.assertNotIn("rbac0-", dockerfile)
        self.assertNotIn("functional/", (ROOT / "Dockerfile").read_text(encoding="utf8"))
        self.assertNotIn("!functional", (ROOT / ".dockerignore").read_text(encoding="utf8"))
        ignore = (FP / "Dockerfile.dockerignore").read_text(encoding="utf8").splitlines()
        self.assertEqual("**", ignore[0])
        self.assertIn("!functional/backend/src/main/**", ignore)
        self.assertNotIn("!backend/src/main/**", ignore)
        self.assertFalse(any(line.startswith("!") and line.endswith("/") for line in ignore))
        self.assertEqual(1, sum(line.startswith("!functional/backend/src/") for line in ignore))
