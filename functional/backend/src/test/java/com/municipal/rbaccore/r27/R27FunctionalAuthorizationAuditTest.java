package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** 验证函数式工程的每次成功读取人员都有独立请求号和唯一允许日志。 */
class R27FunctionalAuthorizationAuditTest extends FunctionalManagementFixture {
  /** 每次成功读取人员都有独立请求号和唯一允许日志。 */
  @Test
  @DisplayName("TC-R27 每次成功读取人员都有独立请求号和唯一允许日志")
  void R27_authorizationAudit() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    ResponseEntity<String> first = request("GET", USERS + "?size=1", admin, null);
    ResponseEntity<String> second = request("GET", USERS + "?size=1", admin, null);
    assertOneLog(first, "AUTHORIZATION", true);
    assertOneLog(second, "AUTHORIZATION", true);
    assertNotEquals(first.getHeaders().getFirst("X-Request-Id"),
        second.getHeaders().getFirst("X-Request-Id"));
  }
}
