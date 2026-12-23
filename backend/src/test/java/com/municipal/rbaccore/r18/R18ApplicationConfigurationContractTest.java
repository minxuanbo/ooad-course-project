package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationConfigurationContractFixture;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证权限树及接口映射的配置边界。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R18ApplicationConfigurationContractTest extends ApplicationConfigurationContractFixture {
  private static final String CONFIGURATION = CONFIGURATION_ROOT + "/save";
  private static final String PERMISSION = "/api/permissions/";

  /** 固定的登录资格不能被资源维护入口停用或用作业务菜单的父节点。 */
  @Test
  @DisplayName("TC-R18 资源维护拒绝修改登录资格及在其下挂载业务权限")
  void R18_protectsLoginAgainstResourceChanges() {
    String admin = token();
    long login = jdbc.queryForObject(
        "SELECT id FROM permissions WHERE system_id=2 AND code='LOGIN'", Long.class);
    assertEquals("INVALID_ARGUMENT",
        call(HttpMethod.PATCH, PERMISSION + login, admin, Map.of("enabled", false), 400)
            .path("code").asText());
    assertEquals("INVALID_ARGUMENT",
        call(HttpMethod.PATCH, PERMISSION + 999, admin, Map.of("parentId", login), 400)
            .path("code").asText());
    assertTrue(jdbc.queryForObject("SELECT enabled FROM permissions WHERE id=?", Boolean.class, login));
    assertEquals(0, jdbc.queryForObject(
        "SELECT COUNT(*) FROM permissions WHERE parent_id=?", Integer.class, login));
  }

  /** 配置保存仍校验本系统映射，写入成功后保留权限主键。 */
  @Test
  @DisplayName("TC-R18 独立保存可更新本应用权限，非法父级或映射不留部分变更")
  void R18_ConfigurationSaveRetainsPermissionIdentity() {
    String admin = token();
    Map<String, Object> valid = mutable(plan(admin));
    valid.put("roleGrants", List.of());
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", valid), 200);
    long permissionId = jdbc.queryForObject(
        "SELECT id FROM permissions WHERE system_id=2 AND code='DOC_READ'", Long.class);

    Map<String, Object> desired = mutable(mapper.convertValue(
        call(HttpMethod.GET, CONFIGURATION_ROOT, admin, null, 200).path("data").path("plan"), Map.class));
    Map<String, Object> permissions = rows(desired, "permissions").stream()
        .filter(item -> item.get("code").equals("DOC_READ"))
        .findFirst()
        .orElseThrow();
    permissions.put("name", "修改后文档读取");
    permissions.put("apiKeys", List.of("GET /api/users"));
    assertEquals("APPLICATION_CONFIGURATION_INVALID",
        call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired), 400)
            .path("code").asText());
    permissions.put("apiKeys", List.of("GET /documents"));
    permissions.put("parentCode", "LOGIN");
    assertEquals("APPLICATION_CONFIGURATION_INVALID",
        call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired), 400)
            .path("code").asText());
    assertEquals("读取文档",
        jdbc.queryForObject("SELECT name FROM permissions WHERE id=?", String.class, permissionId));

    permissions.put("parentCode", "DOC_MENU");
    call(HttpMethod.POST, CONFIGURATION, admin, Map.of("plan", desired), 200);
    assertEquals("修改后文档读取",
        jdbc.queryForObject("SELECT name FROM permissions WHERE id=?", String.class, permissionId));
  }

  /** 关联错误返回配置错误列表，完成时拒绝且不留下半成品。 */
  @Test
  @DisplayName("TC-R18 重复项、循环、跨草稿映射及缺登录资格均不能发布")
  void R18_InvalidConfigurationReferences() {
    String admin = token();
    List<java.util.function.Consumer<Map<String, Object>>> cases = new ArrayList<>();
    cases.add(
        value -> rows(value, "apis").add(new LinkedHashMap<>(rows(value, "apis").getFirst())));
    cases.add(
        value ->
            rows(value, "permissions")
                .add(new LinkedHashMap<>(rows(value, "permissions").getFirst())));
    cases.add(value -> rows(value, "permissions").removeFirst());
    cases.add(value -> rows(value, "permissions").get(3).put("apiKeys", List.of("GET /missing")));
    cases.add(
        value ->
            rows(value, "permissions")
                .get(3)
                .put("apiKeys", List.of("GET /documents", "GET /documents")));
    cases.add(value -> rows(value, "permissions").get(3).put("apiKeys", List.of()));
    cases.add(value -> rows(value, "apis").getFirst().put("enabled", false));
    cases.add(value -> rows(value, "permissions").get(2).put("parentCode", "DOC_MENU"));
    cases.add(value -> rows(value, "permissions").get(3).put("parentCode", "missing"));
    cases.add(value -> rows(value, "permissions").get(3).put("parentCode", "LOGIN"));
    cases.add(value -> value.put("loginPermissionCode", "missing"));
    cases.add(value -> rows(value, "permissions").get(1).put("enabled", false));
    cases.add(value -> rows(value, "permissions").get(1).put("type", "API"));
    cases.add(value -> rows(value, "permissions").get(1).put("apiKeys", List.of("GET /documents")));
    cases.add(value -> rows(value, "permissions").get(1).put("parentCode", "DOC_MENU"));
    cases.add(value -> value.put("loginPermissionCode", "DOC_MENU"));
    cases.add(
        value ->
            rows(value, "roleGrants")
                .add(new LinkedHashMap<>(rows(value, "roleGrants").getFirst())));
    cases.add(value -> rows(value, "roleGrants").getFirst().put("roleId", 999999));
    cases.add(
        value -> rows(value, "roleGrants").getFirst().put("permissionCodes", List.of("missing")));
    cases.add(
        value ->
            rows(value, "roleGrants").getFirst().put("permissionCodes", List.of("LOGIN", "LOGIN")));
    for (java.util.function.Consumer<Map<String, Object>> mutation : cases) {
      Map<String, Object> desired = mutable(plan(admin));
      mutation.accept(desired);
      call(
          HttpMethod.POST,
          CONFIGURATION_ROOT + "/save",
          admin,
          Map.of("plan", desired),
          400);
    }
    assertEquals(
        1, jdbc.queryForObject("SELECT COUNT(*) FROM application_profiles", Integer.class));
  }
}
