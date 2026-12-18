package com.municipal.rbaccore.r38;

import com.municipal.rbaccore.shared.ModelDatabaseFixture;
import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 核对使用建删表模式的模型测试专库守卫。 */
class R38ModelDatabaseGuardTest {
  /** 模型建删表测试不能连接旧库、外部主机或未知数据库。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R38 模型建删表测试不能连接旧库、外部主机或未知数据库。")
  void R38_DestructiveSchemaTestsRejectLegacyOrUnexpectedDatabaseUrls() {
    for (String url :
        List.of(
            "",
            "jdbc:h2:mem:rbac_core_t02_test",
            "jdbc:mysql://127.0.0.1:3317/rbac",
            "jdbc:mysql://127.0.0.1:3317/rbac_test",
            "jdbc:mysql://example.com:3317/rbac_core_t02_test",
            "jdbc:mysql://127.0.0.1:3317/rbac_core_t02_test_backup")) {
      assertThrows(
          IllegalArgumentException.class,
          () -> ModelDatabaseFixture.ModelConfiguration.requireIsolatedDatabase(url));
    }
    assertDoesNotThrow(
        () ->
            ModelDatabaseFixture.ModelConfiguration.requireIsolatedDatabase(
                "jdbc:mysql://127.0.0.1:3317/rbac_core_t02_test?connectionTimeZone=UTC"));
  }
}
