package com.municipal.rbaccore.r41;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 通过两种策略共用的 HTTP 契约核对角色层级。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R41RoleHierarchyHttpTest extends RoleManagementHttpFixture {
  /** 全局范围和当前操作授权都不能替代写继承边的五级资格。 */
  @Test
  @DisplayName("TC-R41 总部普通管理者不可写继承，缺少读取权不可查父角色")
  void R41_checksLevelAndReadIndependently() throws Exception {
    long reader = account("root-with-write", rootId, List.of(permissionIds.get("rbac.roles.hierarchy.write")));
    jdbc.update("UPDATE roles SET management_level=3 WHERE id=?", reader);
    String local = token("root-with-write");
    assertError(request("GET", parents(reader), local, null), 403, "PERMISSION_DENIED");
    assertError(request("PUT", parents(reader), local, Map.of("ids", List.of())),
        403, "MANAGEMENT_SCOPE_DENIED");
    String admin = token("t09-admin");
    assertError(request("PUT", parents(999999L), admin, Map.of("ids", List.of())),
        404, "RESOURCE_NOT_FOUND");
    assertError(request("PUT", parents(reader), admin, Map.of()), 400, "INVALID_ARGUMENT");
  }

  private static final String USER_LIST = "/api/users";
  private static final String CURRENT_ACCOUNT = "/api/me";
  private static final String CURRENT_PERMISSIONS = "/api/me/permissions";
  private static final String DEPARTMENT_BY_ID = "/api/departments/%s";
  private static final String USER_PERMISSIONS = "/api/users/%s/permissions";
  private static final String USER_ROLES = "/api/users/%s/roles";
  private static final String CANDIDATE_ROLES = "/api/users/%s/assignable-roles?q=scoped-candidate";

  /** 空角色不隐含任何父关系，现有系统可用新接口读回空集合。 */
  @Test
  @DisplayName("TC-R41 父角色关系从空集合开始")
  void R41_NewRoleStartsWithoutParents() throws Exception {
    String admin = token("t09-admin");
    long child = create(admin, "hierarchy-child", "继承角色");
    assertEquals(
        0, success(request("GET", parents(child), admin, null), 200).path("parents").size());
  }

  /** 修改和回读方向一致，多父角色可在一次事务中保存。 */
  @Test
  @DisplayName("TC-R41 保存多父角色并拒绝形成环")
  void R41_RejectsCycleAndRetainsParents() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "hierarchy-first", "父角色一");
    long second = create(admin, "hierarchy-second", "父角色二");
    long child = create(admin, "hierarchy-child", "继承角色");
    success(request("PUT", parents(child), admin, Map.of("ids", List.of(first, second))), 200);
    assertEquals(
        2, success(request("GET", parents(child), admin, null), 200).path("parents").size());
    assertError(
        request("PUT", parents(first), admin, Map.of("ids", List.of(child))),
        409,
        "ROLE_INHERITANCE_CYCLE");
    assertEquals(
        0, success(request("GET", parents(first), admin, null), 200).path("parents").size());
  }

  /** 两条相反方向的请求必须在共用根锁内依次决策。 */
  @Test
  @DisplayName("TC-R41 并发新增反向边时只允许一条提交")
  void R41_ConcurrentCycleIsAtomic() throws Exception {
    String admin = token("t09-admin");
    long a = create(admin, "cycle-a", "并发甲");
    long b = create(admin, "cycle-b", "并发乙");
    ExecutorService workers = Executors.newFixedThreadPool(2);
    CountDownLatch waiting = new CountDownLatch(2);
    observedLock.entered.set(waiting);
    try (Connection fence = jdbc.getDataSource().getConnection()) {
      fence.setAutoCommit(false);
      try (PreparedStatement statement =
          fence.prepareStatement("SELECT id FROM departments WHERE id=? FOR UPDATE")) {
        statement.setLong(1, rootId);
        try (ResultSet locked = statement.executeQuery()) {
          assertTrue(locked.next());
        }
      }
      Future<ResponseEntity<String>> first =
          workers.submit(() -> request("PUT", parents(a), admin, Map.of("ids", List.of(b))));
      Future<ResponseEntity<String>> second =
          workers.submit(() -> request("PUT", parents(b), admin, Map.of("ids", List.of(a))));
      assertTrue(waiting.await(15, TimeUnit.SECONDS));
      fence.commit();

      List<ResponseEntity<String>> responses =
          List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
      assertEquals(
          List.of(200, 409),
          responses.stream().map(response -> response.getStatusCode().value()).sorted().toList());
      ResponseEntity<String> rejected =
          responses.stream()
              .filter(response -> response.getStatusCode().value() == 409)
              .findFirst()
              .orElseThrow();
      assertError(rejected, 409, "ROLE_INHERITANCE_CYCLE");
    } finally {
      observedLock.entered.set(null);
      workers.shutdownNow();
    }
    assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM role_inheritance", Long.class));
    assertError(
        request("PUT", parents(a), admin, Map.of("ids", List.of(a))),
        409,
        "ROLE_INHERITANCE_CYCLE");
    assertError(
        request("PUT", parents(a), admin, Map.of("ids", List.of(999999L))),
        404,
        "RESOURCE_NOT_FOUND");
    assertError(
        request("PUT", parents(a), admin, Map.of("ids", List.of(b, b))), 400, "INVALID_ARGUMENT");
    assertError(request("GET", parents(999999L), admin, null), 404, "RESOURCE_NOT_FOUND");
    assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM role_inheritance", Long.class));
  }

  /** 菱形闭包仅贡献一次权限，停用的中间节点中止本分支。 */
  @Test
  @DisplayName("TC-R41 多层多父即时授权，撤一仍有效，撤完拒绝原令牌")
  void R41_EffectivePermissionsFollowCurrentGraphAndSources() throws Exception {
    String admin = token("t09-admin");
    long leaf = create(admin, "grant-source", "实际授权来源");
    long left = create(admin, "bridge-a", "分支甲");
    long right = create(admin, "bridge-b", "分支乙");
    long child = account("inheritor", childId, List.of());
    jdbc.update("UPDATE roles SET management_level=1 WHERE id=?", child);
    grant(admin, leaf, "rbac.login", "rbac.users.read", "rbac.workspace",
        "rbac.users.permissions.read");
    setParents(admin, left, leaf);
    setParents(admin, right, leaf);
    setParents(admin, child, left, right);

    String employee = token("inheritor");
    assertEquals(
        1,
        success(request("GET", CURRENT_ACCOUNT, employee, null), 200)
            .path("user")
            .path("managementLevel")
            .asInt());
    success(request("GET", USER_LIST, employee, null), 200);
    JsonNode menu = permission(employee, "rbac.workspace");
    assertEquals("MENU", menu.path("type").asText());
    assertTrue(menu.path("sources").get(0).path("inherited").asBoolean());
    JsonNode button = permission(employee, "rbac.users.permissions.read");
    assertEquals("BUTTON", button.path("type").asText());
    assertTrue(button.path("sources").get(0).path("inherited").asBoolean());
    JsonNode userRead = permission(employee, "rbac.users.read");
    assertEquals(1, userRead.path("sources").size());
    assertEquals(leaf, userRead.path("sources").get(0).path("roleId").asLong());
    assertEquals(child, userRead.path("sources").get(0).path("assignedRoleId").asLong());
    assertTrue(userRead.path("sources").get(0).path("inherited").asBoolean());

    grant(admin, child, "rbac.login", "rbac.users.read");
    JsonNode both = permission(employee, "rbac.users.read").path("sources");
    assertEquals(2, both.size());
    assertTrue(both.valueStream().anyMatch(source -> !source.path("inherited").asBoolean()));
    grant(admin, child, "rbac.login");

    long employeeId =
        jdbc.queryForObject("SELECT id FROM users WHERE username='inheritor'", Long.class);
    String permissionsPath = USER_PERMISSIONS.formatted(employeeId);
    success(request("GET", permissionsPath, employee, null), 200);
    JsonNode inspected = success(request("GET", permissionsPath, admin, null), 200);
    assertTrue(
        inspected
            .path("permissions")
            .valueStream()
            .filter(item -> item.path("code").asText().equals("rbac.users.read"))
            .anyMatch(
                item ->
                    item.path("sources")
                        .valueStream()
                        .anyMatch(source -> source.path("roleId").asLong() == leaf)));

    success(request("PATCH", role(left), admin, Map.of("enabled", false)), 200);
    success(request("GET", USER_LIST, employee, null), 200);
    setParents(admin, child, left);
    assertError(request("GET", USER_LIST, employee, null), 403, "PERMISSION_DENIED");
    success(request("PATCH", role(left), admin, Map.of("enabled", true)), 200);
    success(request("GET", USER_LIST, employee, null), 200);
    setParents(admin, child);
    assertError(request("GET", USER_LIST, employee, null), 403, "PERMISSION_DENIED");
    assertTrue(permission(employee, "rbac.users.read").isMissingNode());
    assertTrue(permission(employee, "rbac.workspace").isMissingNode());
    assertTrue(permission(employee, "rbac.users.permissions.read").isMissingNode());
    assertError(request("GET", permissionsPath, employee, null), 403, "PERMISSION_DENIED");
    assertEquals(
        0, success(request("GET", parents(child), admin, null), 200).path("parents").size());
  }

  /** 写继承边和级别保护独立，最后一名管理员可依赖有效继承。 */
  @Test
  @DisplayName("TC-R41 移除最后维护者依赖的路径时整笔回滚")
  void R41_LastMaintainerMayDependOnInheritance() throws Exception {
    String admin = token("t09-admin");
    long source = create(admin, "maintainer-source", "维护能力来源");
    grant(admin, source, "rbac.users.read");
    setParents(admin, adminRoleId, source);
    long removed = permissionIds.get("rbac.users.read");
    List<Long> kept = permissionIds.values().stream().filter(id -> id != removed).toList();
    success(request("PUT", selected(adminRoleId), admin, Map.of("ids", kept)), 200);
    success(request("GET", USER_LIST, admin, null), 200);
    assertError(
        request("PUT", parents(adminRoleId), admin, Map.of("ids", List.of())),
        409,
        "LAST_ADMIN_REQUIRED");
    assertEquals(
        source,
        success(request("GET", parents(adminRoleId), admin, null), 200)
            .path("parents")
            .get(0)
            .path("id")
            .asLong());
    success(request("GET", USER_LIST, admin, null), 200);
  }

  /** 部门源须在目标任职节点适用，计划子集则涵盖父角色的完整权限。 */
  @Test
  @DisplayName("TC-R41 使用当前部门策略，层级写入和人员授予均受边界保护")
  void R41_DepartmentPolicyAndGrantSubsetApply() throws Exception {
    String admin = token("t09-admin");
    long source = legacyDepartmentRole("scoped-parent", "部门来源", childId);
    grant(admin, source, "rbac.logs.read");
    long gotChild = account("scope-child", childId, List.of(permissionIds.get("rbac.login")));
    long gotRoot = account("scope-root", rootId, List.of(permissionIds.get("rbac.login")));
    jdbc.update("UPDATE roles SET management_level=1 WHERE id IN (?,?)", gotChild, gotRoot);
    setParents(admin, gotChild, source);
    setParents(admin, gotRoot, source);
    String scoped = token("scope-child");
    assertFalse(permission(scoped, "rbac.logs.read").isMissingNode());
    assertTrue(permission(token("scope-root"), "rbac.logs.read").isMissingNode());
    assertError(
        request(
            "PATCH",
            DEPARTMENT_BY_ID.formatted(childId),
            admin,
            Map.of("roleId", source, "roleAllowed", false)),
        409,
        "ROLE_AVAILABILITY_IN_USE");
    assertFalse(permission(scoped, "rbac.logs.read").isMissingNode());

    long manager =
        account(
            "local-manager",
            childId,
            List.of(
                permissionIds.get("rbac.roles.hierarchy.write"),
                permissionIds.get("rbac.users.roles.candidates.read"),
                permissionIds.get("rbac.users.roles.write")));
    jdbc.update("UPDATE roles SET management_level=3 WHERE id=?", manager);
    String local = token("local-manager");
    assertError(
        request("PUT", parents(gotChild), local, Map.of("ids", List.of(source))),
        403,
        "MANAGEMENT_SCOPE_DENIED");

    long candidate = legacyDepartmentRole("scoped-candidate", "可授角色", childId);
    setParents(admin, candidate, source);
    long user =
        jdbc.queryForObject("SELECT id FROM users WHERE username='scope-child'", Long.class);
    String candidates = CANDIDATE_ROLES.formatted(user);
    assertEquals(0, success(request("GET", candidates, local, null), 200).path("total").asLong());
    String assignment = USER_ROLES.formatted(user);
    assertError(
        request("PUT", assignment, local, Map.of("ids", List.of(gotChild, candidate))),
        403,
        "MANAGEMENT_SCOPE_DENIED");

    grant(
        admin,
        manager,
        "rbac.login",
        "rbac.logs.read",
        "rbac.users.roles.candidates.read",
        "rbac.users.roles.write");
    assertEquals(1, success(request("GET", candidates, local, null), 200).path("total").asLong());
    success(request("PUT", assignment, local, Map.of("ids", List.of(gotChild, candidate))), 200);
    assertEquals(
        1L,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM user_roles WHERE user_id=? AND role_id=?",
            Long.class,
            user,
            candidate));
  }

  /** 通过真实写接口设置完整权限集合。 */
  private void grant(String admin, long role, String... codes) throws Exception {
    List<Long> ids = java.util.Arrays.stream(codes).map(permissionIds::get).toList();
    success(request("PUT", selected(role), admin, Map.of("ids", ids)), 200);
  }

  /** 从 API 保存继承关系并核对响应。 */
  private void setParents(String admin, long child, Long... ids) throws Exception {
    success(request("PUT", parents(child), admin, Map.of("ids", List.of(ids))), 200);
  }

  /** 读取真实本人有效权限，保留缺少这一结果的语义。 */
  private JsonNode permission(String employee, String code) throws Exception {
    return success(request("GET", CURRENT_PERMISSIONS, employee, null), 200)
        .path("permissions")
        .valueStream()
        .filter(item -> item.path("code").asText().equals(code))
        .findFirst()
        .orElse(com.fasterxml.jackson.databind.node.MissingNode.getInstance());
  }

  /** 构造已登记角色的父关系接口。 */
  private String parents(long id) {
    return role(id) + "/parents";
  }
}
