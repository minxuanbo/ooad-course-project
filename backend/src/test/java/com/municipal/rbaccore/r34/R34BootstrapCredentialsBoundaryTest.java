package com.municipal.rbaccore.r34;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.error.ImportException;
import com.municipal.rbaccore.service.port.importing.BootstrapCredentials;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对独立管理员名称及导入凭据边界。 */
class R34BootstrapCredentialsBoundaryTest {
  /** 管理员名称以字符数限制并清理边界，口令不被同样trim或输出。 */
  @Test
  @DisplayName("TC-R34 管理员名称缺失空白或超长均拒绝，最大长度允许")
  void R34_AdministratorNameHasExplicitBoundaries() {
    for (String name : java.util.Arrays.asList(null, " ", "a".repeat(101))) {
      assertEquals("BOOTSTRAP_CONFIG_INVALID", assertThrows(ImportException.class,
          () -> new BootstrapCredentials("employee-test", "admin-test", name)).getCode());
    }
    assertEquals("a".repeat(100), new BootstrapCredentials("employee-test", "admin-test", " " + "a".repeat(100) + " ").getAdminUsername());
  }
}
