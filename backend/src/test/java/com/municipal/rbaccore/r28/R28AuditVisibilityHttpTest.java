package com.municipal.rbaccore.r28;

import static com.mongodb.client.model.Filters.eq;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 核对日志读取资格和请求来源边界。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R28AuditVisibilityHttpTest extends ManagementHttpFixture {
  private static final String ROLE_LIST = "/api/roles";

  /** 真实HTTP采集连接来源，公网伪造转发头不能污染日志并且接口回读包含IP。 */
  @Test
  @DisplayName("TC-R28 登录和实际管理请求记录来源IP且拒绝伪造转发头")
  void R28_RequestSourceIp() throws Exception {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.set("X-Forwarded-For", "203.0.113.77");
    ResponseEntity<String> login =
        http.exchange(
            LOGIN,
            HttpMethod.POST,
            new HttpEntity<>(Map.of("account", "admin", "password", ADMIN_PASSWORD), headers),
            String.class);
    String admin = "Bearer " + body(login).path("data").path("token").asText();
    ResponseEntity<String> denied = request("GET", USERS, null, null);
    ResponseEntity<String> allowed = request("GET", USERS, admin, null);
    ResponseEntity<String> preflight =
        request("POST", ROLE_LIST, token(departmentManager, PASSWORD), Map.of());
    assertEquals(403, preflight.getStatusCode().value());
    for (ResponseEntity<String> response : List.of(login, denied, allowed, preflight)) {
      String ip =
          auditOne(response.getHeaders().getFirst("X-Request-Id")).getString("client_ip");
      assertTrue(java.net.InetAddress.getByName(ip).isLoopbackAddress());
      assertNotEquals("203.0.113.77", ip);
    }
    JsonNode logs =
        body(request("GET", LOGS + "?limit=100", admin, null)).path("data").path("items");
    assertTrue(
        logs.findValuesAsText("clientIp").stream()
            .anyMatch(ip -> ip.contains("127.") || ip.contains(":")));
  }

  /** 日志必须同时具备实际API与共同根，不能只凭公司领导或日志角色名称放行。 */
  @Test
  @DisplayName("TC-R28 日志权限和根范围独立校验，单次判定只记录一次")
  void R28_RequiresGlobalScopeAndLogPermission() throws Exception {
    String leader = token("SG000001", PASSWORD);
    ResponseEntity<String> denied = request("GET", LOGS, leader, null);
    assertEquals(403, denied.getStatusCode().value());
    assertOneLog(denied, "AUTHORIZATION", false);
    long logRole = createRole("t05-log-only", "rbac.logs.read");
    jdbc.update(
        "INSERT INTO role_permissions SELECT ?,id FROM permissions WHERE code='rbac.login'",
        logRole);
    fixtureData().rolePermissions(logRole);
    try {
      jdbc.update(
          "INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", departmentManagerId, logRole);
      fixtureData().userRoles(departmentManagerId);
      String local = token(departmentManager, PASSWORD);
      ResponseEntity<String> scopeDenied = request("GET", LOGS, local, null);
      assertEquals(403, scopeDenied.getStatusCode().value());
      assertEquals("MANAGEMENT_SCOPE_DENIED", body(scopeDenied).get("code").asText());
      assertOneLog(scopeDenied, "AUTHORIZATION", false);
      ResponseEntity<String> invalidOutOfScope = request("GET", LOGS + "?limit=0", local, null);
      assertEquals(403, invalidOutOfScope.getStatusCode().value());
      assertEquals("MANAGEMENT_SCOPE_DENIED", body(invalidOutOfScope).get("code").asText());
      assertOneLog(invalidOutOfScope, "AUTHORIZATION", false);
      long rootLogOnly = fixture("t05-root-log", "00123456780", null, PASSWORD);
      try {
        jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", rootLogOnly, logRole);
        fixtureData().userRoles(rootLogOnly);
        String rootLogToken = token("t05-root-log", PASSWORD);
        ResponseEntity<String> list = request("GET", LOGS, rootLogToken, null);
        assertEquals(200, list.getStatusCode().value());
        long logId = body(list).path("data").path("items").get(0).path("id").asLong();
        assertTrue(logId > 0);
        ResponseEntity<String> detailDenied = request("GET", LOGS + "/" + logId, rootLogToken, null);
        assertEquals(403, detailDenied.getStatusCode().value());
        assertOneLog(detailDenied, "AUTHORIZATION", false);
        assertEquals(403, request("GET", USERS, rootLogToken, null).getStatusCode().value());
      } finally {
        removeFixture(rootLogOnly);
      }
    } finally {
      removeRole(logRole);
      fixtureData().userRoles(departmentManagerId);
    }
    ResponseEntity<String> anonymous = request("GET", USERS + "?size=0", null, null);
    assertEquals(401, anonymous.getStatusCode().value());
    assertOneLog(anonymous, "UNAUTHENTICATED", false);
    String admin = token("admin", ADMIN_PASSWORD);
    ResponseEntity<String> invalid = request("GET", LOGS + "?limit=0", admin, null);
    assertEquals(400, invalid.getStatusCode().value());
    assertEquals(
        0L,
        auditCount(eq("request_id", invalid.getHeaders().getFirst("X-Request-Id"))));
    ResponseEntity<String> allowed =
        request("GET", USERS + "?q=do-not-store-this-query", admin, null);
    assertEquals(200, allowed.getStatusCode().value());
    assertOneLog(allowed, "AUTHORIZATION", true);
    assertEquals(
        USERS,
        auditOne(allowed.getHeaders().getFirst("X-Request-Id")).getString("request_path"));
  }

  /** 根范围与登录资格均不能替代日志读取授权。 */
  @Test
  @DisplayName("TC-R28 根账号仅可登录和匿名访问日志时分别返回403和401")
  void R28_RejectsRootWithoutLogGrantAndAnonymous() throws Exception {
    long role = createRole("r28-login-only", "rbac.login");
    try {
      long user = fixture("r28-root", null, "r28-login-only", PASSWORD);
      try {
        fixtureData().userRoles(user);
        String login = token("r28-root", PASSWORD);
        ResponseEntity<String> denied = request("GET", LOGS, login, null);
        assertEquals(403, denied.getStatusCode().value());
        assertEquals("PERMISSION_DENIED", body(denied).path("code").asText());
        assertOneLog(denied, "AUTHORIZATION", false);
      } finally {
        removeFixture(user);
      }
    } finally {
      removeRole(role);
    }
    ResponseEntity<String> anonymous = request("GET", LOGS, null, null);
    assertEquals(401, anonymous.getStatusCode().value());
    assertOneLog(anonymous, "UNAUTHENTICATED", false);
  }
}
