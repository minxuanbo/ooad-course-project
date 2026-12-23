package com.municipal.rbaccore.r40;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.TestProjectPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对产品构建和部署入口使用现行产物。 */
class R40RuntimeArtifactBoundaryTest {
  private static final Path ROOT = TestProjectPaths.repository();

  /** 旧建表脚本、旧默认配置与触发器安装脚本删除，新链路产物在位。 */
  @Test
  @DisplayName("TC-R40 旧脚本与配置删除且新链路产物在位")
  void R40_LegacyArtifactsAreAbsentAndCoreArtifactsPresent() {
    for (String absent :
        List.of(
            "backend/src/main/resources/schema.sql",
            "backend/src/main/resources/application.yml",
            "deploy/install-login-constraints.sql")) {
      assertFalse(Files.exists(ROOT.resolve(absent)), absent + " 应已删除");
    }
    for (String present :
        List.of(
            "backend/src/main/resources/application-core-runtime.yml",
            "backend/src/main/resources/application-core-import.yml",
            "deploy/rbac-core-schema.sql",
            "deploy/rbac-core-runtime.sql",
            "backend/src/main/java/com/municipal/rbaccore/bootstrap/RbacApplication.java",
            "backend/src/main/java/com/municipal/rbaccore/bootstrap/BootstrapAuthorizationCommand.java")) {
      assertTrue(Files.exists(ROOT.resolve(present)), present + " 必须保留");
    }
  }

  /** 默认打包入口为整改HTTP命令，构建不再依赖旧JDBC starter或丢失MySQL驱动。 */
  @Test
  @DisplayName("TC-R40 构建与部署入口切换到整改链路")
  void R40_BuildAndDeploymentSwitchToCoreRuntime() throws IOException {
    String pom = Files.readString(ROOT.resolve("backend/pom.xml"), StandardCharsets.UTF_8);
    assertTrue(
        pom.contains("<mainClass>com.municipal.rbaccore.bootstrap.RbacApplication</mainClass>"));
    assertFalse(pom.contains("spring-boot-starter-jdbc"));
    assertTrue(pom.contains("com.mysql"));
    assertTrue(pom.contains("clonefactory"));

    String stack = Files.readString(ROOT.resolve("deploy/stack.yml"), StandardCharsets.UTF_8);
    assertFalse(stack.contains("RBAC_DB_URL"));
    assertFalse(stack.contains("RBAC_INITIALIZE"));
    assertTrue(stack.contains("RBAC_CORE_DB_URL"));
    assertTrue(stack.contains("rbac_core"));
    assertTrue(stack.contains("/actuator/health"));

    String script =
        Files.readString(ROOT.resolve("deploy/test-backend.sh"), StandardCharsets.UTF_8);
    assertFalse(script.contains("log-bin-trust-function-creators"));
    assertFalse(script.contains("com/municipal/rbac/*.java"));
    assertTrue(script.contains("src/main/java"));
  }
}
