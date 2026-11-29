package com.municipal.rbaccore.r20;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan;
import com.municipal.rbaccore.shared.ManagementContractFixture;
import com.municipal.rbaccore.shared.OnboardingContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

/** 验证应用配置保存、诊断和开放登录的真实HTTP契约。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R20OnboardingContractTest extends OnboardingContractFixture {
  /** 三种向导操作都先拒绝未认证和无权访问，不把坏输入抢先当作格式错误。 */
  @Test
  @DisplayName("TC-R20 向导匿名及无API账号在解析输入前拒绝")
  void R20_RejectBeforeParsing() {
    for (String path : List.of(WIZARD + "/import", WIZARD + "/check", WIZARD + "/complete")) {
      call(HttpMethod.POST, path, "", Map.of(), 401);
      call(HttpMethod.POST, path, token(2), Map.of(), 403);
    }
    call(HttpMethod.GET, "/api/systems/999999/onboarding", token(), null, 403);
  }

  /** 完成接入真正写入运行期目录，原JWT下一次查询读取当前数据库。 */
  @Test
  @DisplayName("TC-R20 完成接入后动态operationId生效，原授权和人员角色保留")
  void R20_PublishAndUseDynamicCatalog() {
    String admin = token();
    long usersBefore = jdbc.queryForObject("SELECT COUNT(*) FROM user_roles", Long.class);
    long rbacBefore =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
                + " WHERE p.system_id=1",
            Long.class);
    Map<String, Object> plan = plan(admin);
    JsonNode checked =
        call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", plan), 200).path("data");
    assertTrue(checked.path("configurationValid").asBoolean(), checked.path("errors").toString());
    assertEquals(
        "PENDING",
        jdbc.queryForObject("SELECT connection_status FROM systems WHERE id=2", String.class));
    JsonNode published =
        call(
                HttpMethod.POST,
                WIZARD + "/complete",
                admin,
                Map.of("plan", plan, "businessConfirmed", true, "revocationConfirmed", true),
                200)
            .path("data");
    assertEquals("CONNECTED", published.path("system").path("connectionStatus").asText());
    assertEquals(usersBefore, jdbc.queryForObject("SELECT COUNT(*) FROM user_roles", Long.class));
    assertEquals(
        rbacBefore,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
                + " WHERE p.system_id=1",
            Long.class));
    assertEquals(
        999L,
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE system_id=2 AND code='sensitive'", Long.class));
    String application =
        call(
                HttpMethod.POST,
                EXTERNAL_LOGIN,
                "",
                Map.of(
                    "username",
                    "stage4-4",
                    "password",
                    ManagementContractFixture.PASSWORD,
                    "systems",
                    List.of("business")),
                200)
            .path("accessToken")
            .asText();
    assertTrue(
        call(HttpMethod.GET, "/auth/api-permissions/listDocuments", application, null, 200)
            .path("allowed")
            .asBoolean());
    long api =
        jdbc.queryForObject(
            "SELECT id FROM api_resources WHERE system_id=2 AND path_template='/documents'",
            Long.class);
    call(HttpMethod.PATCH, "/api/api-resources/" + api, admin, Map.of("enabled", false), 200);
    assertFalse(
        call(HttpMethod.GET, "/auth/api-permissions/listDocuments", application, null, 200)
            .path("allowed")
            .asBoolean());
    call(HttpMethod.PATCH, "/api/api-resources/" + api, admin, Map.of("enabled", true), 200);
    assertTrue(
        call(HttpMethod.GET, "/auth/api-permissions/listDocuments", application, null, 200)
            .path("allowed")
            .asBoolean());
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", plan, "businessConfirmed", true, "revocationConfirmed", true),
        409);
    JsonNode current = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");
    JsonNode report =
        call(
                HttpMethod.POST,
                WIZARD + "/check",
                admin,
                Map.of(
                    "plan",
                    current,
                    "testAccount",
                    "stage4-4",
                    "testPassword",
                    ManagementContractFixture.PASSWORD),
                200)
            .path("data");
    assertEquals(6, report.path("protocolChecks").size(), report.toString());
    report
        .path("protocolChecks")
        .forEach(check -> assertEquals("PASS", check.path("status").asText(), check.toString()));
  }

  /** 所有字段格式由MVC在资格预检之后拒绝，错误输入不落库。 */
  @Test
  @DisplayName("TC-R20 空值、长度、入口地址和确认字段有直接边界用例")
  void R20_InputBoundaries() {
    String admin = token();
    for (String url :
        List.of(
            "javascript:alert(1)",
            "https://user:secret@example.com",
            "https://example.com/#fragment",
            "not a url",
            "ftp://example.com")) {
      Map<String, Object> desired = plan(admin);
      desired.put("entryUrl", url);
      call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", desired), 400);
    }
    Map<String, Object> desired = plan(admin);
    for (Object bad : List.of("", "a".repeat(65))) {
      desired.put("baseFingerprint", bad);
      call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", desired), 400);
    }
    desired = mutable(plan(admin));
    rows(desired, "apis").add(null);
    call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", desired), 400);
    call(
        HttpMethod.POST,
        WIZARD + "/check",
        admin,
        Map.of("plan", plan(admin), "testAccount", "stage4-4"),
        400);
    call(
        HttpMethod.POST,
        WIZARD + "/check",
        admin,
        Map.of("plan", plan(admin), "testPassword", "fixture"),
        400);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", plan(admin), "businessConfirmed", false, "revocationConfirmed", true),
        400);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", plan(admin), "businessConfirmed", true, "revocationConfirmed", false),
        400);
    call(HttpMethod.POST, WIZARD + "/import", admin, Map.of("document", "x".repeat(1048577)), 400);
    call(HttpMethod.GET, "/api/systems/1/onboarding", admin, null, 409);
    call(HttpMethod.GET, "/api/systems/bad/onboarding", admin, null, 400);
  }

  /** 等待期间别人修改配置时，旧指纹不能覆盖目录或元数据。 */
  @Test
  @DisplayName("TC-R20 并发指纹变化、已移除应用及非五级账号不能完成接入")
  void R20_StaleInactiveAndLevelProtection() {
    String admin = token();
    Map<String, Object> desired = plan(admin);
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=999");
    call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", desired), 409);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        409);
    desired = plan(admin);
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=2");
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        409);
    desired = plan(admin);
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        400);
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code LIKE"
            + " 'rbac.systems.onboarding.%'");
    call(HttpMethod.GET, WIZARD, token(2), null, 403);
  }

  /** 同一HTTP状态可能有多个原因，直接断言稳定业务码方便需求追溯。 */
  @Test
  @DisplayName("TC-R20 新错误码直接覆盖且失败不写配置")
  void R20_StableErrorCodes() {
    String admin = token();
    assertEquals(
        "OPENAPI_INVALID",
        call(
                HttpMethod.POST,
                WIZARD + "/import",
                admin,
                Map.of("document", "openapi: 2.0\npaths: {}"),
                400)
            .path("code")
            .asText());
    assertEquals(
        "ONBOARDING_RBAC_RESERVED",
        call(HttpMethod.GET, "/api/systems/1/onboarding", admin, null, 409).path("code").asText());
    Map<String, Object> desired = plan(admin);
    desired.put("roleGrants", List.of());
    assertEquals(
        "ONBOARDING_INVALID",
        call(
                HttpMethod.POST,
                WIZARD + "/complete",
                admin,
                Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
                400)
            .path("code")
            .asText());
    desired = plan(admin);
    jdbc.update("UPDATE systems SET connection_status='CONNECTED' WHERE id=2");
    assertEquals(
        "ONBOARDING_STALE",
        call(
                HttpMethod.POST,
                WIZARD + "/complete",
                admin,
                Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
                409)
            .path("code")
            .asText());
    assertEquals(
        0, jdbc.queryForObject("SELECT COUNT(*) FROM application_profiles", Integer.class));
  }

  /** 待接入的真实拒绝不能伪装成成功，空白凭据不发登录请求。 */
  @Test
  @DisplayName("TC-R20 待接入与无凭据检查分别表达PENDING，低级别根用户仍拒绝")
  void R20_PendingProbeAndRootLevel() {
    String admin = token();
    JsonNode pending =
        call(
                HttpMethod.POST,
                WIZARD + "/check",
                admin,
                Map.of(
                    "plan",
                    plan(admin),
                    "testAccount",
                    "stage4-4",
                    "testPassword",
                    ManagementContractFixture.PASSWORD),
                200)
            .path("data");
    assertEquals("PENDING", pending.path("protocolChecks").get(0).path("status").asText());
    JsonNode blank =
        call(
                HttpMethod.POST,
                WIZARD + "/check",
                admin,
                Map.of("plan", plan(admin), "testAccount", " ", "testPassword", " "),
                200)
            .path("data");
    assertEquals("TEST_ACCOUNT", blank.path("protocolChecks").get(0).path("code").asText());
    Map<String, Object> invalid = mutable(plan(admin));
    invalid.put("loginPermissionCode", "missing");
    assertFalse(
        call(
                HttpMethod.POST,
                WIZARD + "/check",
                admin,
                Map.of(
                    "plan",
                    invalid,
                    "testAccount",
                    "stage4-4",
                    "testPassword",
                    ManagementContractFixture.PASSWORD),
                200)
            .path("data")
            .path("configurationValid")
            .asBoolean());
    jdbc.update("UPDATE users SET department_id=1 WHERE id=2");
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code LIKE"
            + " 'rbac.systems.onboarding.%'");
    call(HttpMethod.GET, WIZARD, token(2), null, 403);
  }

  /** 人工确认和选权权限在Service仍有防线，不能靠DTO或先前检查放行。 */
  @Test
  @DisplayName("TC-R20 Service重复检查两项确认，变更角色子集还需当前选权API")
  void R20_ServiceConfirmationAndRoleApi() {
    String admin = token();
    OnboardingPlan desired = mapper.convertValue(plan(admin), OnboardingPlan.class);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", WIZARD + "/complete");
    request.setAttribute(
        HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/systems/{id}/onboarding/complete");
    RequestAttributes previous = RequestContextHolder.getRequestAttributes();
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    try {
      for (boolean[] flags : List.of(new boolean[] {false, true}, new boolean[] {true, false})) {
        BusinessException error =
            assertThrows(
                BusinessException.class,
                () -> service.complete("Bearer " + admin, 2L, desired, flags[0], flags[1]));
        assertEquals("ONBOARDING_CONFIRMATION_REQUIRED", error.getCode());
      }
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
    long permission =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE code='rbac.roles.permissions.write'", Long.class);
    jdbc.update("DELETE FROM role_permissions WHERE role_id=1 AND permission_id=?", permission);
    try {
      call(
          HttpMethod.POST,
          WIZARD + "/complete",
          admin,
          Map.of("plan", plan(admin), "businessConfirmed", true, "revocationConfirmed", true),
          403);
    } finally {
      jdbc.update("INSERT INTO role_permissions VALUES(1,?)", permission);
    }
  }
}
