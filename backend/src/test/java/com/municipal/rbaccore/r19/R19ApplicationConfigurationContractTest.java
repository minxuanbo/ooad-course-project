package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementContractFixture;
import com.municipal.rbaccore.shared.ApplicationConfigurationContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证应用配置保存和地址修改的真实HTTP契约。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R19ApplicationConfigurationContractTest extends ApplicationConfigurationContractFixture {
  private static final String DOCUMENT_READ = "/auth/permissions/DOC_READ";
  private static final String DOCUMENT_API = "/auth/api-permissions/DOC_READ";
  private static final String MISSING_SYSTEM_SETUP = "/api/systems/999999/configuration";
  private static final String RBAC_SETUP = "/api/systems/1/configuration";
  private static final String INVALID_SYSTEM_SETUP = "/api/systems/bad/configuration";
  private static final String API_BY_ID = "/api/api-resources/%s";

  private static final String CONFIGURATION = CONFIGURATION_ROOT + "/save";
  private static final String APPLICATION = "/api/systems/2";
  private static final String APPLICATION_ME = "/auth/me";

  /** 分步登记接口不会改变已有启用状态，也不会为接口自动创建授权。 */
  @Test
  @DisplayName("TC-R19 已启用应用可以分步保存未映射接口，登录和业务访问分别判断")
  void R19_SaveWithoutGrantingAccess() {
    String admin = token();
    Map<String, Object> desired = mutable(plan(admin));
    rows(desired, "permissions").removeIf(row -> "DOC_READ".equals(row.get("code")));
    desired.put("roleGrants", List.of());
    call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 200);
    JsonNode saved = call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desiredWithCurrentFingerprint(admin, desired)), 200)
        .path("data");
    assertTrue(saved.at("/system/enabled").asBoolean());
    assertEquals(1, saved.at("/plan/apis").size());
    assertEquals(0, jdbc.queryForObject(
        "SELECT COUNT(*) FROM permission_apis p JOIN api_resources a ON a.id=p.api_id WHERE a.system_id=2",
        Integer.class));
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 403);
    desired.put("roleGrants", List.of(Map.of("roleId", 3, "permissionCodes", List.of("LOGIN"))));
    call(HttpMethod.POST, CONFIGURATION, admin,
        Map.of("plan", desiredWithCurrentFingerprint(admin, desired)), 200);
    String access = call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200)
        .path("accessToken").asText();
    call(HttpMethod.GET, DOCUMENT_API, access, null, 404);
    Map<String, Object> withButton = mutable(plan(admin));
    rows(withButton, "permissions").get(3).put("type", "BUTTON");
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", withButton), 200);
    assertTrue(call(HttpMethod.GET, DOCUMENT_READ, access, null, 200).path("allowed").asBoolean());
    call(HttpMethod.GET, DOCUMENT_API, access, null, 404);
  }

  /** 每次提交前读取当前指纹，保留本次计划内容。 */
  private Map<String, Object> desiredWithCurrentFingerprint(
      String admin, Map<String, Object> desired) {
    desired.put("baseFingerprint", snapshotPlan(admin).get("baseFingerprint"));
    return desired;
  }

  /** 停用即时影响已有令牌，重新启用前仍须检查原有配置与授权。 */
  @Test
  @DisplayName("TC-R19 停用保留配置，下一次请求按应用启停状态判断")
  void R19_CloseLoginAndReopenWithoutChangingConfiguration() {
    String admin = token();
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", plan(admin)), 200);
    call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 200);
    String access = call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200)
        .path("accessToken").asText();
    call(HttpMethod.GET, APPLICATION_ME, access, null, 200);
    JsonNode before = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan");

    JsonNode closed = call(
        HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", false), 200)
        .path("data");
    assertFalse(closed.path("enabled").asBoolean(true));
    call(HttpMethod.GET, APPLICATION_ME, access, null, 403);
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 403);
    JsonNode after = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan");
    assertNotEquals(before.path("baseFingerprint"), after.path("baseFingerprint"));
    for (String field : List.of("apis", "permissions", "roleGrants", "loginPermissionCode")) {
      assertEquals(before.path(field), after.path(field));
    }
    JsonNode reopened = call(
        HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 200).path("data");
    assertTrue(reopened.path("enabled").asBoolean());
    JsonNode grants = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan");
    assertEquals(before.path("roleGrants"), grants.path("roleGrants"));
    call(HttpMethod.POST, EXTERNAL_LOGIN, "", externalCredentials(), 200);
  }

  /** 取回当前指纹与配置，可在测试中进行明确修改。 */
  @SuppressWarnings("unchecked")
  private Map<String, Object> snapshotPlan(String admin) {
    JsonNode plan = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan");
    return mutable(mapper.convertValue(plan, Map.class));
  }

  /** 应用登录只使用统一夹具的虚构账号。 */
  private Map<String, Object> externalCredentials() {
    return Map.of(
        "username", "stage4-4", "password", ManagementContractFixture.PASSWORD,
        "systems", List.of("business"));
  }

  /** 导入和保存操作都先拒绝未认证和无权访问，不把坏输入抢先当作格式错误。 */
  @Test
  @DisplayName("TC-R19 应用配置页匿名及无API账号在解析输入前拒绝")
  void R19_RejectBeforeParsing() {
    for (String path : List.of(CONFIGURATION_ROOT + "/import", CONFIGURATION)) {
      call(HttpMethod.POST, path, "", Map.of(), 401);
      call(HttpMethod.POST, path, token(2), Map.of(), 403);
    }
    call(HttpMethod.GET, MISSING_SYSTEM_SETUP, token(), null, 403);
    String admin = token();
    Map<String, Object> desired = plan(admin);
    JsonNode missing =
        call(
            HttpMethod.POST,
            "/api/systems/999999/configuration/save",
            admin,
            Map.of("plan", desired),
            403);
    assertEquals("MANAGEMENT_SCOPE_DENIED", missing.path("code").asText());
  }

  /** 完成接入真正写入运行期目录，原JWT下一次查询读取当前数据库。 */
  @Test
  @DisplayName("TC-R19 完成接入后新权限短码生效，原授权和人员角色保留")
  void R19_PublishAndUseDynamicCatalog() {
    String admin = token();
    long usersBefore = jdbc.queryForObject("SELECT COUNT(*) FROM user_roles", Long.class);
    long rbacBefore =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM role_permissions rp JOIN permissions p ON p.id=rp.permission_id"
                + " WHERE p.system_id=1",
            Long.class);
    Map<String, Object> plan = plan(admin);
    JsonNode published =
        call(
                HttpMethod.POST,
                CONFIGURATION_ROOT + "/save",
                admin,
                Map.of("plan", plan),
                200)
            .path("data");
    assertFalse(published.path("system").path("enabled").asBoolean(true));
    call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 200);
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
        CONFIGURATION_ROOT + "/save",
        admin,
        Map.of("plan", plan),
        409);
  }

  /** 所有字段格式由MVC在资格预检之后拒绝，错误输入不落库。 */
  @Test
  @DisplayName("TC-R19 指纹、空元素、只读入口与固定登录资格的输入边界")
  void R19_InputBoundaries() {
    String admin = token();
    Map<String, Object> changed = plan(admin);
    changed.put("entryUrl", "https://other.example");
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", changed), 400);
    Map<String, Object> desired = plan(admin);
    for (Object bad : List.of("", "a".repeat(65))) {
      desired.put("baseFingerprint", bad);
      call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired), 400);
    }
    desired = mutable(plan(admin));
    rows(desired, "apis").add(null);
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired), 400);
    call(HttpMethod.POST, CONFIGURATION_ROOT + "/import", admin, Map.of("document", "x".repeat(1048577)), 400);
    call(HttpMethod.GET, RBAC_SETUP, admin, null, 409);
    call(HttpMethod.GET, INVALID_SYSTEM_SETUP, admin, null, 400);

  }

  /** 即使权限表里有同名菜单，缺少应用登记资料时也不能推断登录资格。 */
  @Test
  @DisplayName("TC-R19 缺少应用登记资料时可读取已有权限，但不能启用应用")
  void R19_MissingProfilePreventsActivation() {
    String admin = token();
    jdbc.update("DELETE FROM application_profiles WHERE system_id=2");
    JsonNode snapshot = call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data");
    assertEquals(2, snapshot.at("/plan/permissions").size());
    assertNull(snapshot.at("/system/entryUrl").asText(null));
    assertNull(snapshot.at("/plan/entryUrl").asText(null));
    assertNull(snapshot.at("/plan/loginPermissionCode").asText(null));

    JsonNode failure = call(HttpMethod.PATCH, APPLICATION, admin, Map.of("enabled", true), 400);
    assertEquals("APPLICATION_CONFIGURATION_INVALID", failure.path("code").asText());
    assertTrue(failure.path("message").asText().contains("登录资格"));
    assertFalse(jdbc.queryForObject("SELECT enabled FROM systems WHERE id=2", Boolean.class));
  }

  /** 按钮不能作为父权限，固定登录资格的名称和原始父级都必须保持不变。 */
  @Test
  @DisplayName("TC-R19 拒绝以按钮为父项和改写登录资格的草稿，原配置保持不变")
  void R19_InvalidParentAndLoginChangesLeaveConfigurationIntact() {
    String admin = token();
    Map<String, Object> before = snapshotPlan(admin);
    Map<String, Object> original = plan(admin);
    Map<String, Object> buttonParent = mutable(original);
    rows(buttonParent, "permissions").get(3).put("parentCode", "sensitive");
    assertInvalidPlan(admin, buttonParent, "父权限必须是菜单");

    Map<String, Object> renamedLogin = mutable(original);
    rows(renamedLogin, "permissions").get(1).put("name", "更改后的登录名称");
    assertInvalidPlan(admin, renamedLogin, "登录资格");

    Map<String, Object> blankParent = mutable(original);
    rows(blankParent, "permissions").get(1).put("parentCode", " ");
    assertInvalidPlan(admin, blankParent, "登录资格");
    assertEquals(before, snapshotPlan(admin));
  }

  /** 校验失败必须指出对应的业务原因，不能被表单格式错误掩盖。 */
  private void assertInvalidPlan(String admin, Map<String, Object> draft, String reason) {
    JsonNode failure = call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", draft), 400);
    assertEquals("APPLICATION_CONFIGURATION_INVALID", failure.path("code").asText());
    assertTrue(failure.path("message").asText().contains(reason));
  }

  /** 等待期间别人修改配置时，旧指纹不能覆盖目录或元数据。 */
  @Test
  @DisplayName("TC-R19 并发指纹变化及有效级别限制应用启用")
  void R19_StaleInactiveAndLevelProtection() {
    String admin = token();
    Map<String, Object> desired = plan(admin);
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=999");
    call(
        HttpMethod.POST,
        CONFIGURATION_ROOT + "/save",
        admin,
        Map.of("plan", desired),
        409);
    desired = plan(admin);
    jdbc.update("UPDATE systems SET name='其他管理员改名' WHERE id=2");
    call(
        HttpMethod.POST,
        CONFIGURATION_ROOT + "/save",
        admin,
        Map.of("plan", desired),
        409);
    desired = plan(admin);
    call(
        HttpMethod.POST,
        CONFIGURATION_ROOT + "/save",
        admin,
        Map.of("plan", desired),
        200);
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code LIKE"
            + " 'rbac.systems.configuration.%'");
    fixtureData().rolePermissions(2);
    call(HttpMethod.GET, CONFIGURATION_ROOT, token(2), null, 403);
    call(HttpMethod.DELETE, APPLICATION, admin, null, 200);
    jdbc.update("UPDATE users SET department_id=1 WHERE id=2");
    fixtureData().person(2);
    assertEquals(
        "MANAGEMENT_SCOPE_DENIED",
        call(HttpMethod.GET, CONFIGURATION_ROOT, token(2), null, 403).path("code").asText());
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
  @DisplayName("TC-R19 新错误码直接覆盖且失败不写配置")
  void R19_StableErrorCodes() {
    String admin = token();
    assertEquals(
        "OPENAPI_INVALID",
        call(
                HttpMethod.POST,
                CONFIGURATION_ROOT + "/import",
                admin,
                Map.of("document", "openapi: 2.0\npaths: {}"),
                400)
            .path("code")
            .asText());
    assertEquals(
        "APPLICATION_CONFIGURATION_RBAC_RESERVED",
        call(HttpMethod.GET, RBAC_SETUP, admin, null, 409).path("code").asText());
    Map<String, Object> desired = plan(admin);
    desired.put("loginPermissionCode", "missing");
    JsonNode invalid = call(
        HttpMethod.POST, CONFIGURATION_ROOT + "/save", admin,
        Map.of("plan", desired), 400);
    assertEquals("APPLICATION_CONFIGURATION_INVALID", invalid.path("code").asText());
    assertTrue(invalid.path("message").asText().contains("登录资格"));
    desired = plan(admin);
    jdbc.update("UPDATE systems SET enabled=1 WHERE id=2");
    assertEquals(
        "APPLICATION_CONFIGURATION_STALE",
        call(
                HttpMethod.POST,
                CONFIGURATION_ROOT + "/save",
                admin,
                Map.of("plan", desired),
                409)
            .path("code")
            .asText());
    assertEquals(
        1, jdbc.queryForObject("SELECT COUNT(*) FROM application_profiles", Integer.class));
  }

  /** 保存配置不能绕过角色授权权限。 */
  @Test
  @DisplayName("TC-R19 变更角色子集还需当前选权权限")
  void R19_RequireRolePermission() {
    String admin = token();
    long permission =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE code='rbac.roles.permissions.write'", Long.class);
    jdbc.update("DELETE FROM role_permissions WHERE role_id=1 AND permission_id=?", permission);
    fixtureData().rolePermissions(1);
    try {
      call(
          HttpMethod.POST,
          CONFIGURATION_ROOT + "/save",
          admin,
          Map.of("plan", plan(admin)),
          403);
    } finally {
      jdbc.update("INSERT INTO role_permissions VALUES(1,?)", permission);
      fixtureData().rolePermissions(1);
    }
  }
}
