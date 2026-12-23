package com.municipal.rbaccore.r40;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.ImportConfiguration;
import com.municipal.rbaccore.service.port.error.ImportException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对一次性导入使用明确的数据库与结构配置。 */
class R40ImportDatabaseBoundaryTest {
  /** 不允许旧库、无显式库名或危险DDL配置进入导入上下文。 */
  @Test
  @DisplayName("TC-R40 导入命令拒绝旧库和自动重建结构")
  void R40_RejectsUnsafeDatabaseAndInitializationSettings() {
    for (String url :
        List.of(
            "",
            "jdbc:mysql://127.0.0.1:3317/rbac",
            "jdbc:mysql://127.0.0.1:3317/rbac_test",
            "jdbc:h2:mem:rbac_core",
            "jdbc:mysql://127.0.0.1:3317/rbac_core_backup")) {
      assertEquals(
          "IMPORT_DATABASE_UNSAFE",
          assertThrows(
                  ImportException.class,
                  () ->
                      ImportConfiguration.requireIsolatedDatabase(
                          url, "never", "validate", "false"))
              .getCode());
    }
    String valid = "jdbc:mysql://127.0.0.1:3317/rbac_core?connectionTimeZone=UTC";
    assertDoesNotThrow(
        () -> ImportConfiguration.requireIsolatedDatabase(valid, "never", "validate", "false"));
    assertThrows(
        ImportException.class,
        () -> ImportConfiguration.requireIsolatedDatabase(valid, "always", "validate", "false"));
    assertThrows(
        ImportException.class,
        () -> ImportConfiguration.requireIsolatedDatabase(valid, "never", "create-drop", "false"));
    assertThrows(
        ImportException.class,
        () -> ImportConfiguration.requireIsolatedDatabase(valid, "never", "validate", "true"));
  }
}
