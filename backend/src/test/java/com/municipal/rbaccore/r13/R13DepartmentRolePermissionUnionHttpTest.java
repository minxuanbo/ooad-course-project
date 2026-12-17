package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 以真实角色分配和两个应用受众验证共享角色权限并集。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
class R13DepartmentRolePermissionUnionHttpTest extends ExternalIdentityContractFixture {
  private static final String ROLES = "/api/roles";
  private static final String PERMISSIONS_PATH = ROLES + "/%d/permissions";
  private static final String ROOT_DEPARTMENT = "/api/departments/1";
  private static final String USERS = "/api/users";

  /** 部门内两条重叠来源去重，撤掉最后一条后旧令牌立即按目标应用重算。 */
  @Test
  @DisplayName("TC-R13 多个可用角色跨应用合并去重并按来源撤权")
  void R13_combinesCurrentCrossApplicationPermissions() {
    String admin = adminLogin();
    long rbacLogin = permissionId("rbac.login");
    long rbacReadUsers = permissionId("rbac.users.read");
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id NOT IN (100,101)");
    jdbc.update("INSERT INTO role_permissions VALUES(2,?)", rbacLogin);
    fixtureData().rolePermissions(2);
    long first = configureRole(admin, "shared-course-first", List.of(rbacReadUsers, 103L));
    long second = configureRole(admin, "shared-course-second", List.of(rbacReadUsers, 103L));
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(2L, first, second)), 200);

    String course = courseLogin();
    String management = request(
        RBAC_LOGIN, HttpMethod.POST, null,
        Map.of("account", "r29-employee", "password", PASSWORD), 200)
        .path("data").path("token").asText();
    assertCurrentGrants(course, management);

    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(2L, second)), 200);
    assertCurrentGrants(course, management);

    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(2L)), 200);
    assertFalse(request(API_AUTHORITY, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
    assertFalse(request(PERMISSION_QUERY, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
    request(USERS, HttpMethod.GET, management, null, 403);
    request(RBAC_ME, HttpMethod.GET, management, null, 200);
    request(ME, HttpMethod.GET, course, null, 200);
  }

  /** 应用预置来源保持授予保护，直接权限仍可分别属于多个系统。 */
  @Test
  @DisplayName("TC-R13 应用预置来源不限制角色跨应用选权")
  void R13_presetSourceDoesNotFilterOtherApplications() {
    String admin = adminLogin();
    jdbc.update(
        "UPDATE roles SET role_type='APPLICATION_PRESET',application_id=2 WHERE id=2");
    long rbacLogin = permissionId("rbac.login");
    long rbacReadUsers = permissionId("rbac.users.read");
    request(PERMISSIONS_PATH.formatted(2), HttpMethod.PUT, admin,
        Map.of("ids", List.of(100L, 101L, 103L, rbacLogin, rbacReadUsers)), 200);
    assertTrue(request(API_AUTHORITY, HttpMethod.GET, courseLogin(), null, 200)
        .path("allowed").asBoolean());
    String management = request(
        RBAC_LOGIN, HttpMethod.POST, null,
        Map.of("account", "r29-employee", "password", PASSWORD), 200)
        .path("data").path("token").asText();
    request(USERS, HttpMethod.GET, management, null, 200);
  }

  /** 配置共享定义、跨应用权限和独立节点资格。 */
  private long configureRole(String admin, String code, List<Long> permissions) {
    long role = request(ROLES, HttpMethod.POST, admin,
        Map.of("code", code, "name", code, "type", "DEPARTMENT_CUSTOM"), 201)
        .path("data").path("id").asLong();
    request(PERMISSIONS_PATH.formatted(role), HttpMethod.PUT, admin,
        Map.of("ids", permissions), 200);
    request(ROOT_DEPARTMENT, HttpMethod.PATCH, admin,
        Map.of("roleId", role, "roleAllowed", true), 204);
    return role;
  }

  /** 课程权限短码只出现一次，映射 API 和 RBAC 人员 API 分别有权。 */
  private void assertCurrentGrants(String course, String management) {
    JsonNode effective = request(ME, HttpMethod.GET, course, null, 200).path("permissions");
    int occurrences = 0;
    for (JsonNode permission : effective) {
      if ("TC".equals(permission.asText())) occurrences++;
    }
    assertEquals(1, occurrences);
    assertTrue(request(API_AUTHORITY, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
    request(USERS, HttpMethod.GET, management, null, 200);
  }

  /** 按系统和业务短码查当前夹具的权限编号。 */
  private long permissionId(String code) {
    return jdbc.queryForObject(
        "SELECT id FROM permissions WHERE system_id=1 AND code=?", Long.class, code);
  }

  /** 两人共享同一来源，分别撤销时只影响被修改的人员关联。 */
  @Test
  @DisplayName("TC-R13 两人共享角色时撤销其中一人的来源不改变另一人的权限")
  void R13_RevokeOnlyOneMembership() {
    String admin = adminLogin();
    jdbc.update("INSERT INTO application_profiles(system_id,login_permission_code) VALUES(2,'LOGIN')");
    long shared = configureRole(admin, "shared-r13", List.of(100L, 101L, 103L));
    long extra = configureRole(admin, "extra-r13", List.of(100L, 102L, 103L));
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(shared, extra)), 200);
    request(TARGET_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(shared)), 200);
    String first = courseLogin();
    String second = courseLogin("r29-unassigned");
    assertCourseSources(first, "shared-r13", "extra-r13");
    assertCourseSources(second, "shared-r13");
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(extra)), 200);
    assertCourseSources(first, "extra-r13");
    assertCourseSources(second, "shared-r13");
    request(PERMISSIONS_PATH.formatted(shared), HttpMethod.PUT, admin,
        Map.of("ids", List.of(100L)), 200);
    assertFalse(request(API_AUTHORITY, HttpMethod.GET, second, null, 200).path("allowed").asBoolean());
    assertCourseSources(first, "extra-r13");
    request(TARGET_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of()), 200);
    request(ME, HttpMethod.GET, second, null, 403);
    assertCourseSources(first, "extra-r13");
  }

  /** 不依赖返回顺序，逐人核对有效来源与同一权限只出现一次。 */
  private void assertCourseSources(String token, String... expected) {
    JsonNode identity = request(ME, HttpMethod.GET, token, null, 200);
    Set<String> codes = new HashSet<>();
    identity.path("roles").forEach(role -> codes.add(role.asText()));
    assertEquals(expected.length, identity.path("roles").size());
    assertEquals(Set.of(expected), codes);
    List<String> permissions = new ArrayList<>();
    identity.path("permissions").forEach(permission -> permissions.add(permission.asText()));
    assertEquals(codes.contains("shared-r13"), permissions.contains("MTR"));
    assertEquals(codes.contains("extra-r13"), permissions.contains("MTRC"));
    assertEquals(1, Collections.frequency(permissions, "TC"));
  }
}
