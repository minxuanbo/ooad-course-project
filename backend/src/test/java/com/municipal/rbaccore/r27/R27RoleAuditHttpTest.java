package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对授权事件的记录与失败隔离。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R27RoleAuditHttpTest extends RoleManagementHttpFixture {
  /** POST成功状态必须与最小日志一致，不能把201记成默认200。 */
  @Test
  @DisplayName("TC-R27 角色创建最小日志记录实际201状态且不含请求体")
  void R27_LogsActualCreationStatus() throws Exception {
    ResponseEntity<String> response =
        request(
            "POST",
            ROLES,
            token("t09-admin"),
            Map.of("code", "audit-created", "name", "只存角色不存请求体"));

    success(response, 201);
    String requestId = response.getHeaders().getFirst("X-Request-Id");
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_id=?",
            Integer.class,
            requestId));
    assertEquals(
        201,
        jdbc.queryForObject(
            "SELECT http_status FROM authorization_logs WHERE request_id=?",
            Integer.class,
            requestId));
    assertEquals(
        ROLES,
        jdbc.queryForObject(
            "SELECT request_path FROM authorization_logs WHERE request_id=?",
            String.class,
            requestId));
  }
}
