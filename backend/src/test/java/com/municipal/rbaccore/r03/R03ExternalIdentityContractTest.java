package com.municipal.rbaccore.r03;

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

  /** 工号认证与教师准入独立于RBAC管理准入，两个令牌受众不能混用。 */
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
        jdbc.queryForObject(
            "SELECT app_code FROM authorization_logs WHERE event_type='LOGIN_SUCCESS' AND"
                + " request_path='/auth/login' ORDER BY id DESC LIMIT 1",
            String.class));
    request(
        RBAC_LOGIN,
        HttpMethod.POST,
        null,
        Map.of("account", "r29-employee", "password", PASSWORD),
        403);
    request(RBAC_ME, HttpMethod.GET, token, null, 401);
    request(ME, HttpMethod.GET, adminLogin(), null, 401);
  }

  /** 无教师标记和系统停用不能通过普通员工的账号凭据绕过准入。 */
  @Test
  @DisplayName("TC-R03 教师准入、系统启用和未知短码均失败关闭")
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
        jdbc.queryForMap(
            "SELECT event_type,allowed,http_status,reason,app_code"
                + " FROM authorization_logs WHERE request_id=?",
            requestId);
    assertEquals("LOGIN_FAILED", audit.get("event_type"));
    assertEquals(false, audit.get("allowed"));
    assertEquals(status, audit.get("http_status"));
    assertEquals(reason, audit.get("reason"));
    assertEquals("rbac", audit.get("app_code"));
  }
}
