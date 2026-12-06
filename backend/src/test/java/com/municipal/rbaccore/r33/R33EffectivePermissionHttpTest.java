package com.municipal.rbaccore.r33;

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

/** R33：本人及人员有效权限按应用组织、取去重并集并显示来源角色。 */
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
class R33EffectivePermissionHttpTest extends PersonnelManagementHttpFixture {
  /** 多角色同一权限去重，来源角色分别保留，应用信息随项返回。 */
  @Test
  @DisplayName("TC-R33 多角色同一权限去重并保留多个来源")
  void R33_UnionsDuplicatePermissionAcrossRoles() throws Exception {
    long overlap =
        role(
            "t11-overlap",
            List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login")),
            true);
    assign(deptUserId, overlap);
    JsonNode items = success(request("GET", "/api/me/permissions", token(DEPT), null), 200);
    JsonNode usersRead = find(items, "rbac.users.read");
    assertNotNull(usersRead);
    assertEquals(1, count(items, "rbac.users.read"));
    assertEquals("rbac", usersRead.get("systemCode").asText());
    assertTrue(usersRead.get("systemEnabled").asBoolean());
    List<String> sources = sourceCodes(usersRead);
    assertTrue(sources.contains("t11-personnel"));
    assertTrue(sources.contains("t11-overlap"));
    JsonNode login = find(items, "rbac.login");
    assertEquals(1, count(items, "rbac.login"));
    assertTrue(sourceCodes(login).containsAll(List.of("t11-personnel", "t11-overlap")));
  }

  /** 撤单个来源仍有效，撤完全部来源即失效，旧JWT在下一请求重算。 */
  @Test
  @DisplayName("TC-R33 单源撤销仍有效，全部撤销即失效")
  void R33_RevocationRecalculatesPerRequest() throws Exception {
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
    String root = token(ROOT);
    String path = USERS + "/" + employeeUserId + "/permissions";
    JsonNode both = success(request("GET", path, root, null), 200);
    assertEquals(2, sourceCodes(find(both, "rbac.users.read")).size());
    unassign(employeeUserId, roleA);
    JsonNode remaining = success(request("GET", path, root, null), 200);
    JsonNode usersRead = find(remaining, "rbac.users.read");
    assertNotNull(usersRead);
    assertEquals(List.of("t11-source-b"), sourceCodes(usersRead));
    unassign(employeeUserId, roleB);
    JsonNode empty = success(request("GET", path, root, null), 200);
    assertNull(find(empty, "rbac.users.read"));
    assertNull(find(empty, "rbac.login"));
  }

  /** 停用角色与停用应用都不贡献有效权限，重新启用后恢复。 */
  @Test
  @DisplayName("TC-R33 角色停用与应用停用分别生效")
  void R33_DisabledRoleAndApplicationExcluded() throws Exception {
    long roleA =
        role(
            "t11-active-role",
            List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login")),
            true);
    assign(employeeUserId, roleA);
    long courseSystem = externalSystem("course", "课程系统");
    long coursePermission = externalPermission(courseSystem, "course.login", "课程登录");
    long courseRole = role("t11-course-role", List.of(coursePermission), true);
    assign(employeeUserId, courseRole);
    String root = token(ROOT);
    String path = USERS + "/" + employeeUserId + "/permissions";
    try {
      JsonNode active = success(request("GET", path, root, null), 200);
      assertNotNull(find(active, "rbac.users.read"));
      JsonNode course = find(active, "course.login");
      assertNotNull(course);
      assertEquals("course", course.get("systemCode").asText());
      // 停用角色后其来源消失；人员没有其它来源时该权限消失。
      jdbc.update("UPDATE roles SET enabled=0 WHERE id=?", roleA);
      JsonNode noRole = success(request("GET", path, root, null), 200);
      assertNull(find(noRole, "rbac.users.read"));
      jdbc.update("UPDATE roles SET enabled=1 WHERE id=?", roleA);
      // 停用外部应用仅移除该应用权限，RBAC 权限保留。
      jdbc.update("UPDATE systems SET enabled=0 WHERE id=?", courseSystem);
      JsonNode noApp = success(request("GET", path, root, null), 200);
      assertNull(find(noApp, "course.login"));
      assertNotNull(find(noApp, "rbac.users.read"));
    } finally {
      jdbc.update("UPDATE systems SET enabled=1 WHERE id=?", courseSystem);
    }
  }

  /** 部门可用角色关系变更即时影响有效权限。 */
  @Test
  @DisplayName("TC-R33 部门可用角色关系变更即时生效")
  void R33_DepartmentRuleGatesRole() throws Exception {
    jdbc.update(
        "INSERT INTO roles(code,name,enabled,role_type) VALUES('t11-dept-gate','t11-dept-gate',1,'DEPARTMENT_CUSTOM')");
    long deptRole =
        jdbc.queryForObject("SELECT id FROM roles WHERE code='t11-dept-gate'", Long.class);
    jdbc.update(
        "INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)",
        deptRole,
        permissionIds.get("rbac.login"));
    jdbc.update(
        "INSERT INTO role_department_rules(role_id,department_id,allowed) VALUES(?,?,0)",
        deptRole,
        grandchildId);
    assign(employeeUserId, deptRole);
    String root = token(ROOT);
    String path = USERS + "/" + employeeUserId + "/permissions";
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
  @DisplayName("TC-R33 读取授权、未知目标与空结果区分")
  void R33_ViewRequiresPermissionAndDistinguishesStates() throws Exception {
    String employeePath = USERS + "/" + employeeUserId + "/permissions";
    assertError(request("GET", employeePath, token(DEPT), null), 403, "PERMISSION_DENIED");
    assertError(
        request("GET", USERS + "/999999999/permissions", token(ROOT), null),
        404,
        "RESOURCE_NOT_FOUND");
    JsonNode empty = success(request("GET", employeePath, token(ROOT), null), 200);
    assertEquals(0, empty.size());
  }

  private long externalSystem(String code, String name) {
    jdbc.update(
        "INSERT INTO systems(code,name,enabled,connection_status) VALUES(?,?,1,'CONNECTED')",
        code,
        name);
    return jdbc.queryForObject("SELECT id FROM systems WHERE code=?", Long.class, code);
  }

  private long externalPermission(long systemId, String code, String name) {
    jdbc.update(
        "INSERT INTO permissions(system_id,code,name,type,enabled) VALUES(?,?,?,?,1)",
        systemId,
        code,
        name,
        "MENU");
    return jdbc.queryForObject("SELECT id FROM permissions WHERE code=?", Long.class, code);
  }

  private void assign(long userId, long roleId) {
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", userId, roleId);
  }

  private void unassign(long userId, long roleId) {
    jdbc.update("DELETE FROM user_roles WHERE user_id=? AND role_id=?", userId, roleId);
  }

  private JsonNode find(JsonNode items, String code) {
    for (JsonNode item : items) if (code.equals(item.get("code").asText())) return item;
    return null;
  }

  private int count(JsonNode items, String code) {
    int found = 0;
    for (JsonNode item : items) if (code.equals(item.get("code").asText())) found++;
    return found;
  }

  private List<String> sourceCodes(JsonNode item) {
    List<String> codes = new ArrayList<>();
    item.get("sources").forEach(source -> codes.add(source.get("roleCode").asText()));
    return codes;
  }
}
