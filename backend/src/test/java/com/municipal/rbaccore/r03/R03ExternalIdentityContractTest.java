package com.municipal.rbaccore.r03;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Sorts.descending;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证各应用分别检查登录资格和管理端准入。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R03ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  private static final String COURSE = "course-project-management";

  /** 工号认证与课程应用准入独立于RBAC管理准入，两个令牌受众不能混用。 */
  @Test
  @DisplayName("TC-R03 课程应用准入独立于RBAC管理准入，身份令牌按系统隔离")
  void R03_CourseLoginDoesNotBypassManagement() {
    String token = courseLogin();
    JsonNode identity = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("2", identity.path("subject").asText());
    assertEquals("r29-course", identity.path("roles").get(0).asText());
    assertTrue(identity.path("permissions").toString().contains("\"TC\""));
    assertEquals(
        "course-project-management",
        auditCollection().find(and(eq("request_path", "/auth/login"), eq("event_type", "LOGIN_SUCCESS"))).sort(descending("_id")).first().getString("app_code"));
    request(
        RBAC_LOGIN,
        HttpMethod.POST,
        null,
        Map.of("account", "r29-employee", "password", PASSWORD),
        403);
    request(RBAC_ME, HttpMethod.GET, token, null, 401);
    request(ME, HttpMethod.GET, adminLogin(), null, 401);
  }

  /** 无课程登录授权和系统停用不能通过普通员工的账号凭据绕过准入。 */
  @Test
  @DisplayName("TC-R03 应用准入、系统启用和未知短码均失败关闭")
  void R03_ApplicationEligibilityAndUnknownPermission() {
    assertEquals(
        "APPLICATION_ACCESS_DENIED",
        request(
                LOGIN,
                HttpMethod.POST,
                null,
                Map.of(
                    "username",
                    "r29-unassigned",
                    "password",
                    PASSWORD,
                    "systems",
                    List.of("course-project-management")),
                403)
            .path("code")
            .asText());
    String token = courseLogin();
    assertFalse(
        request(UNKNOWN_PERMISSION, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=2");
    request(ME, HttpMethod.GET, token, null, 403);
  }

  /** 两个状态条件缺一不可，未知或不可用应用在验证凭据前被拒绝。 */
  @Test
  @DisplayName("TC-R03 未知应用及启停接入混合状态拒绝登录并按请求标识记录审计")
  void R03_ApplicationStateRejectsBeforeCredentialCheck() {
    assertApplicationUnavailable("unknown-r03-system");
    jdbc.update("UPDATE systems SET enabled=0,connection_status='CONNECTED' WHERE id=2");
    assertApplicationUnavailable(COURSE);
    jdbc.update("UPDATE systems SET enabled=1,connection_status='PENDING' WHERE id=2");
    assertApplicationUnavailable(COURSE);
  }

  /** 外部端点要求明确一个有效应用编码，管理端走自己的登录入口。 */
  @Test
  @DisplayName("TC-R03 非法应用选择及管理端编码返回400并保留拒绝日志")
  void R03_RejectsMalformedApplicationSelection() {
    Map<String, Object> body = new HashMap<>();
    body.put("username", "r29-employee");
    body.put("password", PASSWORD);
    assertApplicationRejected(body, 400, "INVALID_ARGUMENT");
    body.put("systems", null);
    assertApplicationRejected(body, 400, "INVALID_ARGUMENT");
    for (Object systems :
        List.of(
            List.of(),
            List.of(COURSE, COURSE),
            List.of(" "),
            List.of("a".repeat(101)),
            List.of(1),
            COURSE,
            List.of("rbac"))) {
      body.put("systems", systems);
      assertApplicationRejected(body, 400, "INVALID_ARGUMENT");
    }
  }

  /** 只确认应用不可用，不根据口令正确性泄露凭据校验结果。 */
  private void assertApplicationUnavailable(String application) {
    for (String password : List.of(PASSWORD, "wrong-r03")) {
      assertApplicationRejected(
          Map.of("username", "r29-employee", "password", password, "systems", List.of(application)),
          403,
          "APPLICATION_ACCESS_DENIED");
    }
  }

  /** 目标应用尚未确认时，响应和持久化拒绝都使用当前请求的标识。 */
  private void assertApplicationRejected(Map<String, Object> input, int status, String reason) {
    ResponseEntity<JsonNode> response = http.postForEntity(LOGIN, input, JsonNode.class);
    assertEquals(status, response.getStatusCode().value());
    JsonNode body = response.getBody();
    assertNotNull(body);
    assertEquals(reason, body.path("code").asText());
    assertTrue(body.path("data").isNull());
    assertFalse(body.has("accessToken"));
    String requestId = response.getHeaders().getFirst("X-Request-Id");
    assertNotNull(requestId);
    assertEquals(requestId, body.path("requestId").asText());
    Map<String, Object> audit =
        auditOne(requestId);
    assertEquals("LOGIN_FAILED", audit.get("event_type"));
    assertEquals(false, audit.get("allowed"));
    assertEquals(status, audit.get("http_status"));
    assertEquals(reason, audit.get("reason"));
    assertEquals("rbac", audit.get("app_code"));
  }

  /** 应用可用且凭据正确时，分别隔离角色与登录权限的启停。 */
  @Test
  @DisplayName("TC-R03 停用唯一角色或登录权限均拒绝首次准入，恢复后可登录")
  void R03_RequiresEnabledLoginChain() {
    Map<String, Object> input =
        Map.of("username", "r29-employee", "password", PASSWORD, "systems", List.of(COURSE));
    jdbc.update("INSERT INTO application_profiles(system_id,login_permission_code) VALUES(2,'LOGIN')");
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=2");
    assertAdmissionDenied(input);
    jdbc.update("UPDATE roles SET enabled=1 WHERE id=2");
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=100");
    assertAdmissionDenied(input);
    jdbc.update("UPDATE permissions SET enabled=1 WHERE id=100");
    assertFalse(courseLogin().isBlank());
  }

  /** 没有发布过登录项的旧接入按该应用的有效授权准入，不从短码名称推断。 */
  @Test
  @DisplayName("TC-R03 未登记登录短码时仍核对目标应用的实际有效权限")
  void R03_LegacyAdmissionRequiresSomePermission() {
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=100");
    assertFalse(courseLogin().isBlank());
    jdbc.update("UPDATE permissions SET enabled=0 WHERE system_id=2");
    assertAdmissionDenied(
        Map.of("username", "r29-employee", "password", PASSWORD, "systems", List.of(COURSE)));
  }

  /** 通过响应标识核对同一次失败只记一条审计且没有签发令牌。 */
  private void assertAdmissionDenied(Map<String, Object> input) {
    ResponseEntity<JsonNode> response = http.postForEntity(LOGIN, input, JsonNode.class);
    assertEquals(403, response.getStatusCode().value());
    JsonNode body = response.getBody();
    assertEquals("APPLICATION_ACCESS_DENIED", body.path("code").asText());
    assertTrue(body.path("data").isNull());
    assertFalse(body.has("accessToken"));
    var event = auditOne(response.getHeaders().getFirst("X-Request-Id"));
    assertEquals(COURSE, event.getString("app_code"));
    assertEquals("LOGIN_FAILED", event.getString("event_type"));
    assertEquals(false, event.getBoolean("allowed"));
    assertEquals("APPLICATION_ACCESS_DENIED", event.getString("reason"));
  }
}
