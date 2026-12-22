package com.municipal.rbaccore.r09;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** R09 ：本人及人员有效权限按应用组织、取去重并集并显示来源角色。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R09EffectivePermissionHttpTest extends PersonnelManagementHttpFixture {
  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String PERSON_PERMISSIONS = "/api/users/%s/permissions";

  /** 多角色同一权限去重，来源角色分别保留，应用信息随项返回。 */
  @Test
  @DisplayName("TC-R09 多角色同一权限去重并保留多个来源")
  void R09_UnionsDuplicatePermissionAcrossRoles() throws Exception {
    long overlap =
        role(
            "t11-overlap",
            List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login")),
            true);
    assign(deptUserId, overlap);
    JsonNode items = success(request("GET", SELF_PERMISSIONS, token(DEPT), null), 200);
    JsonNode usersRead = find(items, "rbac.users.read");
    assertNotNull(usersRead);
    assertEquals(1, count(items, "rbac.users.read"));
    assertEquals("rbac", usersRead.get("systemCode").asText());
    assertTrue(usersRead.get("systemEnabled").asBoolean());
    assertEquals("rbac.workspace", usersRead.path("navigationMenu").asText());
    List<String> sources = sourceCodes(usersRead);
    assertTrue(sources.contains("t11-personnel"));
    assertTrue(sources.contains("t11-overlap"));
    JsonNode login = find(items, "rbac.login");
    assertEquals(1, count(items, "rbac.login"));
    assertTrue(login.path("login").asBoolean());
    assertTrue(sourceCodes(login).containsAll(List.of("t11-personnel", "t11-overlap")));
    jdbc.update("DELETE FROM permission_apis WHERE permission_id=?", permissionIds.get("rbac.users.read"));
    JsonNode withoutMapping = success(request("GET", SELF_PERMISSIONS, token(DEPT), null), 200);
    assertFalse(find(withoutMapping, "rbac.users.read").has("navigationMenu"));
  }

  /** 撤单个来源仍有效，撤完全部来源即失效，旧JWT在下一请求重算。 */
  @Test
  @DisplayName("TC-R09 单源撤销仍有效，全部撤销即失效")
  void R09_RevocationRecalculatesPerRequest() throws Exception {
    long roleA =
        role(
            "t11-source-a",
            List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login")),
            true);
    long roleB =
        role(
            "t11-source-b",
            List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login")),
            true);
    assign(employeeUserId, roleA);
    assign(employeeUserId, roleB);
    String jwt = token(EMPLOYEE);
    JsonNode both = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    assertEquals(2, sourceCodes(find(both, "rbac.users.read")).size());
    unassign(employeeUserId, roleA);
    JsonNode remaining = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    JsonNode usersRead = find(remaining, "rbac.users.read");
    assertNotNull(usersRead);
    assertEquals(List.of("t11-source-b"), sourceCodes(usersRead));
    unassign(employeeUserId, roleB);
    assertError(request("GET", SELF_PERMISSIONS, jwt, null), 403, "MANAGEMENT_ACCESS_DENIED");
  }

  /** 停用角色与停用应用都不贡献有效权限，重新启用后恢复。 */
  @Test
  @DisplayName("TC-R09 角色停用与应用停用分别生效")
  void R09_DisabledRoleAndApplicationExcluded() throws Exception {
    long roleA =
        role(
            "t11-active-role",
            List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login")),
            true);
    assign(employeeUserId, roleA);
    long courseSystem = externalSystem("course", "课程系统");
    long coursePermission = externalPermission(courseSystem, "course.login", "课程登录");
    long courseRole = role("t11-course-role", List.of(coursePermission), true);
    jdbc.update(
        "INSERT INTO application_profiles(system_id,login_permission_code) VALUES(?,?)",
        courseSystem,
        "course.login");
    jdbc.update(
        "UPDATE permissions SET name='目录访问' WHERE id IN (?,?)",
        coursePermission,
        permissionIds.get("rbac.users.read"));
    assign(employeeUserId, courseRole);
    String root = token(ROOT);
    String path = PERSON_PERMISSIONS.formatted(employeeUserId);
    try {
      JsonNode active = success(request("GET", path, root, null), 200);
      assertNotNull(find(active, "rbac.users.read"));
      JsonNode course = find(active, "course.login");
      assertNotNull(course);
      assertEquals("course", course.get("systemCode").asText());
      assertTrue(course.path("login").asBoolean());
      assertEquals(course.path("name"), find(active, "rbac.users.read").path("name"));
      // 停用角色后其来源消失；人员没有其它来源时该权限消失。
      jdbc.update("UPDATE roles SET enabled=0 WHERE id=?", roleA);
      JsonNode noRole = success(request("GET", path, root, null), 200);
      assertNull(find(noRole, "rbac.users.read"));
      assertEquals(
          false,
          findField(noRole.path("roles"), "roleCode", "t11-active-role")
              .path("roleEnabled")
              .booleanValue());
      jdbc.update("UPDATE roles SET enabled=1 WHERE id=?", roleA);
      // 停用外部应用仅移除该应用权限，RBAC 权限保留。
      jdbc.update("UPDATE systems SET connection_status='PENDING' WHERE id=?", courseSystem);
      JsonNode pending = success(request("GET", path, root, null), 200);
      assertNull(find(pending, "course.login"));
      assertEquals("PENDING", findField(pending.path("applications"), "code", "course")
          .path("connectionStatus").asText());
      jdbc.update("UPDATE systems SET connection_status='CONNECTED' WHERE id=?", courseSystem);
      jdbc.update("UPDATE systems SET enabled=0 WHERE id=?", courseSystem);
      JsonNode noApp = success(request("GET", path, root, null), 200);
      assertNull(find(noApp, "course.login"));
      assertNotNull(find(noApp, "rbac.users.read"));
      assertEquals(
          false,
          findField(noApp.path("applications"), "code", "course").path("enabled").booleanValue());
    } finally {
      jdbc.update("UPDATE systems SET enabled=1 WHERE id=?", courseSystem);
    }
  }

  /** 部门可用角色关系变更即时影响有效权限。 */
  @Test
  @DisplayName("TC-R09 部门可用角色关系变更即时生效")
  void R09_DepartmentRuleGatesRole() throws Exception {
    fixtureData().role(null, "t11-dept-gate", "t11-dept-gate", "DEPARTMENT_CUSTOM", null, null, null);
    long deptRole =
        jdbc.queryForObject("SELECT id FROM roles WHERE code='t11-dept-gate'", Long.class);
    jdbc.update(
        "INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)",
        deptRole,
        permissionIds.get("rbac.login"));
    fixtureData().rolePermissions(deptRole);
    jdbc.update(
        "INSERT INTO role_department_rules(role_id,department_id,allowed) VALUES(?,?,0)",
        deptRole,
        grandchildId);
    assign(employeeUserId, deptRole);
    String root = token(ROOT);
    String path = PERSON_PERMISSIONS.formatted(employeeUserId);
    assertNull(find(success(request("GET", path, root, null), 200), "rbac.login"));
    jdbc.update(
        "UPDATE role_department_rules SET allowed=1 WHERE role_id=? AND department_id=?",
        deptRole,
        grandchildId);
    JsonNode enabled = success(request("GET", path, root, null), 200);
    JsonNode login = find(enabled, "rbac.login");
    assertNotNull(login);
    assertTrue(sourceCodes(login).contains("t11-dept-gate"));
  }

  /** 查看他人需要独立读取能力，未知人员404，无有效权限返回空数组。 */
  @Test
  @DisplayName("TC-R09 读取授权、未知目标与空结果区分")
  void R09_ViewRequiresPermissionAndDistinguishesStates() throws Exception {
    String employeePath = PERSON_PERMISSIONS.formatted(employeeUserId);
    assertError(request("GET", employeePath, token(DEPT), null), 403, "PERMISSION_DENIED");
    assertError(
        request("GET", PERSON_PERMISSIONS.formatted(999999999L), token(ROOT), null),
        404,
        "RESOURCE_NOT_FOUND");
    JsonNode empty = success(request("GET", employeePath, token(ROOT), null), 200);
    assertEquals(0, empty.path("permissions").size());
  }

  /** 详情读取权覆盖全组织，授撤后原会话立即采用新授权。 */
  @Test
  @DisplayName("TC-R09 授予详情读取权后可查全组织，撤回后拒绝")
  void R09_EmployeePermissionsFollowIndependentGrant() throws Exception {
    long readRole =
        role("t11-effective-reader", List.of(permissionIds.get("rbac.users.permissions.read")), true);
    String jwt = token(DEPT);
    String local = PERSON_PERMISSIONS.formatted(employeeUserId);
    String other = PERSON_PERMISSIONS.formatted(rootUserId);
    assertError(request("GET", other, jwt, null), 403, "PERMISSION_DENIED");

    assign(deptUserId, readRole);
    success(request("GET", local, jwt, null), 200);
    JsonNode details = success(request("GET", other, jwt, null), 200);
    assertNotNull(find(details, "rbac.login"));
    assertError(
        request("GET", PERSON_PERMISSIONS.formatted(999999999L), jwt, null),
        404,
        "RESOURCE_NOT_FOUND");

    unassign(deptUserId, readRole);
    assertError(request("GET", other, jwt, null), 403, "PERMISSION_DENIED");
  }

  /** 登记独立应用供本用例验证跨应用授权。 */
  private long externalSystem(String code, String name) {
    jdbc.update(
        "INSERT INTO systems(code,name,enabled,connection_status) VALUES(?,?,1,'CONNECTED')",
        code,
        name);
    return jdbc.queryForObject("SELECT id FROM systems WHERE code=?", Long.class, code);
  }

  /** 创建可由应用独立登记的直接权限。 */
  private long externalPermission(long systemId, String code, String name) {
    jdbc.update(
        "INSERT INTO permissions(system_id,code,name,type,enabled) VALUES(?,?,?,?,1)",
        systemId,
        code,
        name,
        "MENU");
    return jdbc.queryForObject("SELECT id FROM permissions WHERE code=?", Long.class, code);
  }

  /** 为夹具员工增加角色来源。 */
  private void assign(long userId, long roleId) {
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", userId, roleId);
    fixtureData().userRoles(userId);
  }

  /** 仅撤回指定来源，不影响其他角色。 */
  private void unassign(long userId, long roleId) {
    jdbc.update("DELETE FROM user_roles WHERE user_id=? AND role_id=?", userId, roleId);
    fixtureData().userRoles(userId);
  }

  private JsonNode find(JsonNode items, String code) {
    return findField(items.path("permissions"), "code", code);
  }

  /** 按契约稳定编码定位数组实体。 */
  private JsonNode findField(JsonNode items, String field, String value) {
    for (JsonNode item : items) {
      if (value.equals(item.path(field).asText())) return item;
    }
    return null;
  }

  private int count(JsonNode items, String code) {
    int found = 0;
    for (JsonNode item : items.path("permissions")) {
      if (code.equals(item.path("code").asText())) found++;
    }
    return found;
  }

  private List<String> sourceCodes(JsonNode item) {
    List<String> codes = new ArrayList<>();
    item.get("sources").forEach(source -> codes.add(source.get("roleCode").asText()));
    return codes;
  }
}
