package com.municipal.rbaccore.r21;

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
class R21OnboardingContractTest extends OnboardingContractFixture {
  private static final String DOCUMENT_READ = "/auth/permissions/DOC_READ";
  private static final String DOCUMENT_API = "/auth/api-permissions/DOC_READ";
  private static final String MISSING_SYSTEM_SETUP = "/api/systems/999999/onboarding";
  private static final String RBAC_SETUP = "/api/systems/1/onboarding";
  private static final String INVALID_SYSTEM_SETUP = "/api/systems/bad/onboarding";
  private static final String API_BY_ID = "/api/api-resources/%s";

  private static final String CONFIGURATION = WIZARD + "/complete";
  private static final String APPLICATION = "/api/systems/2";
  private static final String APPLICATION_ME = "/auth/me";

  /** 停用时可逐步配置，启用只能使用符合条件的已保存配置。 */
  @Test
  @DisplayName("TC-R21 停用期间保存配置，补齐授权与映射后显式启用")
  void R21_SaveBeforeActivationAndOpenExplicitly() {
    String admin = token();
    Map<String, Object> desired = mutable(plan(admin));
    rows(desired, "permissions").removeIf(row -> row.get("code").equals("DOC_READ"));
    desired.put("roleGrants", List.of());

    JsonNode saved = call(
        HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired, "activate", false), 200)
        .path("data");
    assertEquals("PENDING", saved.path("system").path("connectionStatus").asText());
    assertFalse(saved.path("system").path("enabled").asBoolean());
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM api_resources WHERE system_id=2 AND path_template='/documents'",
            Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
                + " WHERE p.system_id=2 AND p.code='LOGIN'", Integer.class));
    assertEquals("APPLICATION_ACCESS_DENIED",
        call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 403).path("code").asText());

    assertEquals("ONBOARDING_INVALID",
        call(HttpMethod.PATCH, APPLICATION, admin, Map.of("connectionStatus", "CONNECTED"), 400)
            .path("code").asText());
    Map<String, Object> incomplete = snapshotPlan(admin);
    assertEquals("ONBOARDING_INVALID",
        call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", incomplete, "activate", true), 400)
            .path("code").asText());
    JsonNode stillClosed = call(
        HttpMethod.POST, CONFIGURATION, admin,
        Map.of("plan", incomplete, "activate", false, "businessConfirmed", true,
            "revocationConfirmed", true), 200).path("data");
    assertEquals("PENDING", stillClosed.path("system").path("connectionStatus").asText());

    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", plan(admin), "activate", false), 200);
    JsonNode opened = call(
        HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 200)
        .path("data");
    assertEquals("CONNECTED", opened.path("connectionStatus").asText());
    assertTrue(opened.path("enabled").asBoolean());
    Map<String, Object> connected = snapshotPlan(admin);
    connected.put("entryUrl", "https://new-documents.example");
    JsonNode edited = call(
        HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", connected, "activate", false), 200)
        .path("data");
    assertEquals("CONNECTED", edited.path("system").path("connectionStatus").asText());
    assertTrue(edited.path("system").path("enabled").asBoolean());
    assertEquals("https://new-documents.example", edited.path("plan").path("entryUrl").asText());
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200);
  }

  /** 部分映射停用的菜单或按钮不能满足启用接口的开放条件。 */
  @Test
  @DisplayName("TC-R21 启用接口须有可实际生效的权限映射")
  void R21_RejectActivationWithIneffectiveMapping() {
    String admin = token();
    Map<String, Object> desired = mutable(plan(admin));
    rows(desired, "apis").add(Map.of("method", "GET", "path", "/archive", "enabled", false));
    Map<String, Object> documentPermission =
        rows(desired, "permissions").stream()
            .filter(row -> row.get("code").equals("DOC_READ"))
            .findFirst()
            .orElseThrow();
    documentPermission.put("type", "BUTTON");
    documentPermission.put("apiKeys", List.of("GET /documents", "GET /archive"));
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired, "activate", false), 200);
    Map<String, Object> saved = snapshotPlan(admin);

    JsonNode diagnosis =
        call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", saved), 200).path("data");
    assertFalse(diagnosis.path("configurationValid").asBoolean());
    assertTrue(diagnosis.path("errors").toString().contains("GET /documents"));
    JsonNode rejected =
        call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", saved, "activate", true), 400);
    assertEquals("ONBOARDING_INVALID", rejected.path("code").asText());
    JsonNode unchanged = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data");
    assertEquals("PENDING", unchanged.path("system").path("connectionStatus").asText());
    assertEquals(saved, snapshotPlan(admin));

    rows(saved, "permissions").stream()
        .filter(row -> row.get("code").equals("DOC_READ"))
        .findFirst()
        .orElseThrow()
        .put("apiKeys", List.of("GET /documents"));
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", saved, "activate", true), 200);
    String access =
        call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200)
            .path("accessToken")
            .asText();
    assertTrue(
        call(HttpMethod.GET, DOCUMENT_READ, access, null, 200)
            .path("allowed")
            .asBoolean());
    call(HttpMethod.GET, DOCUMENT_API, access, null, 404);
  }

  /** 停用即时影响已有令牌，重新启用前仍须检查原有配置与授权。 */
  @Test
  @DisplayName("TC-R21 停用保留配置，下一次请求按应用启停状态判断")
  void R21_CloseLoginAndReopenWithoutChangingConfiguration() {
    String admin = token();
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", plan(admin), "activate", true), 200);
    String access = call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200)
        .path("accessToken").asText();
    call(HttpMethod.GET, APPLICATION_ME, access, null, 200);
    JsonNode before = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");

    JsonNode closed = call(
        HttpMethod.PATCH, APPLICATION, admin, Map.of("connectionStatus", "PENDING"), 200)
        .path("data");
    assertFalse(closed.path("enabled").asBoolean());
    assertEquals("PENDING", closed.path("connectionStatus").asText());
    call(HttpMethod.GET, APPLICATION_ME, access, null, 403);
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 403);
    JsonNode after = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");
    assertNotEquals(before.path("baseFingerprint"), after.path("baseFingerprint"));
    for (String field : List.of("apis", "permissions", "roleGrants", "loginPermissionCode")) {
      assertEquals(before.path(field), after.path(field));
    }
    Map<String, Object> withoutLogin = snapshotPlan(admin);
    withoutLogin.put("roleGrants", List.of(Map.of("roleId", 3, "permissionCodes", List.of())));
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", withoutLogin, "activate", true), 200);
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 403);
    call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", false), 200);
    JsonNode activeWithoutGrant =
        call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 200).path("data");
    assertTrue(activeWithoutGrant.path("enabled").asBoolean());
    assertEquals("CONNECTED", activeWithoutGrant.path("connectionStatus").asText());
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 403);
    call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", false), 200);
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", plan(admin), "activate", false), 200);

    Map<String, Object> withoutRoleChanges = snapshotPlan(admin);
    withoutRoleChanges.put("roleGrants", List.of());
    JsonNode diagnosis =
        call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", withoutRoleChanges), 200)
            .path("data");
    assertTrue(diagnosis.path("configurationValid").asBoolean(), diagnosis.path("errors").toString());
    JsonNode reopened = call(
        HttpMethod.PATCH, APPLICATION, admin, Map.of("connectionStatus", "CONNECTED"), 200).path("data");
    assertTrue(reopened.path("enabled").asBoolean());
    assertEquals("CONNECTED", reopened.path("connectionStatus").asText());
    JsonNode grants = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");
    assertEquals(before.path("roleGrants"), grants.path("roleGrants"));
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200);
  }

  /** 取回当前指纹与配置，可在测试中进行明确修改。 */
  @SuppressWarnings("unchecked")
  private Map<String, Object> snapshotPlan(String admin) {
    JsonNode plan = call(HttpMethod.GET, WIZARD, admin, null, 200).path("data").path("plan");
    return mutable(mapper.convertValue(plan, Map.class));
  }

  /** 应用登录只使用统一夹具的虚构账号。 */
  private Map<String, Object> externalCredentials() {
    return Map.of(
        "username", "stage4-4", "password", ManagementContractFixture.PASSWORD,
        "systems", List.of("business"));
  }

  /** 三种向导操作都先拒绝未认证和无权访问，不把坏输入抢先当作格式错误。 */
  @Test
  @DisplayName("TC-R21 向导匿名及无API账号在解析输入前拒绝")
  void R21_RejectBeforeParsing() {
    for (String path : List.of(WIZARD + "/import", WIZARD + "/check", WIZARD + "/complete")) {
      call(HttpMethod.POST, path, "", Map.of(), 401);
      call(HttpMethod.POST, path, token(2), Map.of(), 403);
    }
    call(HttpMethod.GET, MISSING_SYSTEM_SETUP, token(), null, 403);
    String admin = token();
    Map<String, Object> desired = plan(admin);
    JsonNode missing =
        call(
            HttpMethod.POST,
            "/api/systems/999999/onboarding/complete",
            admin,
            Map.of("plan", desired, "activate", false),
            403);
    assertEquals("MANAGEMENT_SCOPE_DENIED", missing.path("code").asText());
  }

  /** 完成接入真正写入运行期目录，原JWT下一次查询读取当前数据库。 */
  @Test
  @DisplayName("TC-R21 完成接入后新权限短码生效，原授权和人员角色保留")
  void R21_PublishAndUseDynamicCatalog() {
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
        call(HttpMethod.GET, DOCUMENT_API, application, null, 200)
            .path("allowed")
            .asBoolean());
    long api =
        jdbc.queryForObject(
            "SELECT id FROM api_resources WHERE system_id=2 AND path_template='/documents'",
            Long.class);
    call(HttpMethod.PATCH, API_BY_ID.formatted(api), admin, Map.of("enabled", false), 200);
    assertFalse(
        call(HttpMethod.GET, DOCUMENT_API, application, null, 200)
            .path("allowed")
            .asBoolean());
    call(HttpMethod.PATCH, API_BY_ID.formatted(api), admin, Map.of("enabled", true), 200);
    assertTrue(
        call(HttpMethod.GET, DOCUMENT_API, application, null, 200)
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
  @DisplayName("TC-R21 空值、长度、入口地址和确认字段有直接边界用例")
  void R21_InputBoundaries() {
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
    call(HttpMethod.GET, RBAC_SETUP, admin, null, 409);
    call(HttpMethod.GET, INVALID_SYSTEM_SETUP, admin, null, 400);

    Map<String, Object> legacy = mutable(
        Map.of("plan", plan(admin), "businessConfirmed", true, "revocationConfirmed", false));
    legacy.put("activate", null);
    JsonNode unchanged = call(HttpMethod.POST, CONFIGURATION, admin, legacy, 400);
    assertEquals("INVALID_ARGUMENT", unchanged.path("code").asText());
    legacy.put("revocationConfirmed", true);
    JsonNode opened = call(HttpMethod.POST, CONFIGURATION, admin, legacy, 200).path("data");
    assertEquals("CONNECTED", opened.path("system").path("connectionStatus").asText());
  }

  /** 等待期间别人修改配置时，旧指纹不能覆盖目录或元数据。 */
  @Test
  @DisplayName("TC-R21 并发指纹变化及有效级别限制应用启用")
  void R21_StaleInactiveAndLevelProtection() {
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
    jdbc.update("UPDATE systems SET name='其他管理员改名' WHERE id=2");
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        409);
    desired = plan(admin);
    JsonNode disabled =
        call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", desired), 200).path("data");
    assertTrue(disabled.path("configurationValid").asBoolean());
    call(
        HttpMethod.POST,
        WIZARD + "/complete",
        admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
        200);
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code LIKE"
            + " 'rbac.systems.onboarding.%'");
    fixtureData().rolePermissions(2);
    call(HttpMethod.GET, WIZARD, token(2), null, 403);
    call(HttpMethod.DELETE, APPLICATION, admin, null, 200);
    jdbc.update("UPDATE users SET department_id=1 WHERE id=2");
    fixtureData().person(2);
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code='rbac.systems.write'");
    fixtureData().rolePermissions(2);
    assertEquals("MANAGEMENT_SCOPE_DENIED",
        call(HttpMethod.PATCH, APPLICATION, token(2), Map.of("enabled", true), 403)
            .path("code").asText());
    assertFalse(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=2", Boolean.class));
  }

  /** 同一HTTP状态可能有多个原因，直接断言稳定业务码方便需求追溯。 */
  @Test
  @DisplayName("TC-R21 新错误码直接覆盖且失败不写配置")
  void R21_StableErrorCodes() {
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
        call(HttpMethod.GET, RBAC_SETUP, admin, null, 409).path("code").asText());
    Map<String, Object> desired = plan(admin);
    desired.put("loginPermissionCode", "missing");
    JsonNode invalid = call(
        HttpMethod.POST, WIZARD + "/complete", admin,
        Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true), 400);
    assertEquals("ONBOARDING_INVALID", invalid.path("code").asText());
    assertTrue(invalid.path("message").asText().contains("菜单与权限"));
    assertTrue(invalid.path("message").asText().contains("登录资格"));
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
  @DisplayName("TC-R21 待接入与无凭据检查分别表达PENDING，低级别根用户仍拒绝")
  void R21_PendingProbeAndRootLevel() {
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
    JsonNode loginCheck = pending.path("protocolChecks").get(0);
    assertEquals("PENDING", loginCheck.path("status").asText());
    assertEquals("当前应用未启用。启用后可重新诊断。", loginCheck.path("message").asText());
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
    fixtureData().person(2);
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code LIKE"
            + " 'rbac.systems.onboarding.%'");
    fixtureData().rolePermissions(2);
    call(HttpMethod.GET, WIZARD, token(2), null, 403);
  }

  /** 人工确认和选权权限在Service仍有防线，不能靠DTO或先前检查放行。 */
  @Test
  @DisplayName("TC-R21 Service重复检查两项确认，变更角色子集还需当前选权API")
  void R21_ServiceConfirmationAndRoleApi() {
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
    fixtureData().rolePermissions(1);
    try {
      call(
          HttpMethod.POST,
          WIZARD + "/complete",
          admin,
          Map.of("plan", plan(admin), "businessConfirmed", true, "revocationConfirmed", true),
          403);
    } finally {
      jdbc.update("INSERT INTO role_permissions VALUES(1,?)", permission);
      fixtureData().rolePermissions(1);
    }
  }
}
