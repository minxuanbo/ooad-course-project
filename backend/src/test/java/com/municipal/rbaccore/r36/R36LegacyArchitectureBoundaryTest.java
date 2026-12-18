package com.municipal.rbaccore.r36;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.TestProjectPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 校验应用入口和分层中已废弃的依赖边界。 */
class R36LegacyArchitectureBoundaryTest {
  private static final Path ROOT = TestProjectPaths.repository();

  /** 主源码不再出现独立公司模型、统一标识、会话、交接、归档扩展及旧JDBC调用。 */
  @Test
  @DisplayName("TC-R36 主源码与前端不再引用已清除旧物")
  void R36_LegacyIdentifiersAreRemovedFromMainSources() throws IOException {
    List<String> forbidden =
        List.of(
            "employee_no",
            "employeeNo",
            "login_identifiers",
            "Handover",
            "handover",
            "authorization_changes",
            "role_management_permissions",
            "management_scopes",
            "JdbcTemplate",
            "companies",
            "companyId",
            "session-hours",
            "RBAC_DB_",
            "RBAC_INITIALIZE");
    List<Path> scopes =
        List.of(
            ROOT.resolve("backend/src/main/java"),
            ROOT.resolve("backend/src/main/resources"),
            ROOT.resolve("frontend/src"));
    for (Path scope : scopes) {
      try (Stream<Path> files = Files.walk(scope)) {
        for (Path file : files.filter(Files::isRegularFile).toList()) {
          String text = Files.readString(file, StandardCharsets.UTF_8);
          for (String word : forbidden) {
            assertFalse(text.contains(word), file + " 仍引用已清除旧物: " + word);
          }
        }
      }
    }
  }

  /** 共享支撑已归入各层，旧包不再作为运行时依赖。 */
  @Test
  @DisplayName("TC-R36 旧包已移除且共享支撑只保留一份")
  void R36_OldPackageIsRemoved() {
    assertFalse(Files.exists(ROOT.resolve("backend/src/main/java/com/municipal/rbac")));
    assertTrue(
        Files.exists(
            ROOT.resolve(
                "backend/src/main/java/com/municipal/rbaccore/api/shared/ApiResponse.java")));
  }
}
