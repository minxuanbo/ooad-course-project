package com.municipal.rbaccore.r17;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对人员停用、调动及关系变化。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R17RoleTransferCleanupHttpTest extends RoleManagementHttpFixture {
  private static final String DEPARTMENT_BY_ID = "/api/departments/%s";

  /** 原任职节点未获准的历史关联不能在人员调动后直接生效。 */
  @Test
  @DisplayName("TC-R17 调往允许节点不会恢复原节点已失效的角色")
  void R17_TransferDoesNotActivateStaleAssignment() throws Exception {
    String admin = token("t09-admin");
    account("stale-department-role-employee", childId, List.of());
    long userId = jdbc.queryForObject(
        "SELECT id FROM users WHERE username='stale-department-role-employee'", Long.class);
    long role = success(request("POST", ROLES, admin, Map.of(
        "code", "stale-viewer", "name", "目录查看", "type", "DEPARTMENT_CUSTOM")), 201)
        .path("id").asLong();
    success(request("PUT", selected(role), admin,
        Map.of("ids", List.of(permissionIds.get("rbac.users.read")))), 200);
    assertEquals(204, request("PATCH", DEPARTMENT_BY_ID.formatted(rootId), admin,
        Map.of("roleId", role, "roleAllowed", true)).getStatusCode().value());
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", userId, role);
    fixtureData().userRoles(userId);
    assertFalse(effective.allows(userId, "GET", USERS));

    success(request("PUT", USERS + "/" + userId + "/department", admin,
        Map.of("departmentId", rootId)), 200);
    assertFalse(effective.allows(userId, "GET", USERS));
    assertEquals(0, jdbc.queryForObject(
        "SELECT count(*) FROM user_roles WHERE user_id=? AND role_id=?",
        Integer.class, userId, role));
  }

  /** 部门角色的定义、范围读取、差集分配和实时失效共同验证。 */
  @Test
  @DisplayName("TC-R17 部门领导只能分配适用且权限为本人子集的部门角色，调动原子撤权")
  void R17_DepartmentAssignmentAndTransfer() throws Exception {
    String admin = token("t09-admin");
    account("t35-manager", childId, new ArrayList<>(permissionIds.values()));
    account("t35-employee", childId, List.of());
    jdbc.update("UPDATE roles SET management_level=3 WHERE code='t35-manager'");
    jdbc.update("UPDATE roles SET management_level=1 WHERE code='t35-employee'");
    long target =
        jdbc.queryForObject("SELECT id FROM users WHERE username='t35-employee'", Long.class);
    long managerId =
        jdbc.queryForObject("SELECT id FROM users WHERE username='t35-manager'", Long.class);
    long baseRole =
        jdbc.queryForObject("SELECT id FROM roles WHERE code='t35-employee'", Long.class);
    String manager = token("t35-manager");
    JsonNode created =
        success(
            request(
                "POST",
                ROLES,
                admin,
                Map.of(
                    "code",
                    "t35-dept",
                    "name",
                    "工程查看",
                    "type",
                    "DEPARTMENT_CUSTOM")),
            201);
    long role = created.path("id").asLong();
    assertEquals(204, request("PATCH", DEPARTMENT_BY_ID.formatted(childId), admin,
        Map.of("roleId", role, "roleAllowed", true)).getStatusCode().value());
    long allowed = permissionIds.get("rbac.users.read");
    success(request("PUT", selected(role), admin, Map.of("ids", List.of(allowed))), 200);
    JsonNode listed =
        success(request("GET", ROLES + "?type=DEPARTMENT_CUSTOM", manager, null), 200);
    assertEquals(1, listed.path("total").asInt());
    assertEquals(role, listed.path("items").get(0).path("id").asLong());
    success(request("GET", selected(role), manager, null), 200);
    // 全局自定义不能借部门领导资格授予；本人/同级保护同样独立。
    long global = create(admin, "t35-global", "全局空角色");
    assertError(
        request(
            "PUT",
            USERS + "/" + target + "/roles",
            manager,
            Map.of("ids", List.of(baseRole, global))),
        403,
        "MANAGEMENT_SCOPE_DENIED");

    assertError(
        request("POST", ROLES, manager, Map.of("code", "bad", "name", "禁止")),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", USERS + "/" + managerId + "/roles", manager, Map.of("ids", List.of(role))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    JsonNode candidates =
        success(
            request("GET", USERS + "/" + target + "/assignable-roles?q=t35-dept", manager, null),
            200);
    assertEquals(1, candidates.path("total").asInt());
    success(
        request(
            "PUT",
            USERS + "/" + target + "/roles",
            manager,
            Map.of("ids", List.of(baseRole, role))),
        200);
    assertTrue(effective.allows(target, "GET", USERS));
    // 独立数据变化不能复用分配时结论；每次真实授权读取当前归属。
    jdbc.update("UPDATE users SET department_id=? WHERE id=?", rootId, target);
    fixtureData().person(target);
    assertFalse(effective.allows(target, "GET", USERS));
    jdbc.update("UPDATE users SET department_id=? WHERE id=?", childId, target);
    fixtureData().person(target);
    jdbc.update(
        "INSERT INTO departments(code,name,parent_id,type) VALUES('transfer-other','其他部门',?,'DEPARTMENT')",
        rootId);
    long other = jdbc.queryForObject(
        "SELECT id FROM departments WHERE code='transfer-other'", Long.class);
    assertEquals(204, request("PATCH", DEPARTMENT_BY_ID.formatted(other), admin,
        Map.of("roleId", role, "roleAllowed", true)).getStatusCode().value());
    success(request("PUT", USERS + "/" + target + "/department", admin,
        Map.of("departmentId", other)), 200);
    assertTrue(effective.allows(target, "GET", USERS));
    success(
        request("PUT", USERS + "/" + target + "/department", admin, Map.of("departmentId", rootId)),
        200);
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM user_roles WHERE user_id=? AND role_id=?",
            Integer.class,
            target,
            role));
    assertFalse(effective.allows(target, "GET", USERS));
    assertError(
        request(
            "PUT", USERS + "/" + target + "/roles", admin, Map.of("ids", List.of(baseRole, role))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    success(request("PUT", USERS + "/" + target + "/department", admin,
        Map.of("departmentId", childId)), 200);
    assertFalse(effective.allows(target, "GET", USERS));
  }
}
