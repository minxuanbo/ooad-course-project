package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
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
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R18PersonnelStatusAndTransferHttpTest extends PersonnelManagementHttpFixture {
  private static final String ME = "/api/me";

  /** 停用保留角色与部门，旧令牌401、再次登录401且不接受恢复指令。 */
  @Test
  @DisplayName("TC-R18 停用保留关联并使会话与登录失效")
  void R18_DisableEndsSessionAndLogin() throws Exception {
    String root = token(ROOT);

    success(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(personnelRoleId))),
        200);
    String employee = token(EMPLOYEE);
    JsonNode disabled =
        success(request("PATCH", status(employeeUserId), root, Map.of("enabled", false)), 200);
    assertFalse(disabled.get("enabled").asBoolean());
    assertEquals(grandchildId, disabled.get("departmentId").asLong());
    assertEquals(List.of(personnelRoleId), longs(disabled.get("roleIds")));

    assertError(request("GET", USERS, employee, null), 401, "SESSION_INVALID");
    assertError(login(EMPLOYEE), 401, "LOGIN_FAILED");
    assertError(
        request("PATCH", status(employeeUserId), root, Map.of("enabled", true)),
        400,
        "INVALID_ARGUMENT");
    JsonNode repeated =
        success(request("PATCH", status(employeeUserId), root, Map.of("enabled", false)), 200);
    assertFalse(repeated.get("enabled").asBoolean());
    assertEquals(List.of(personnelRoleId), savedRoleIds(employeeUserId));
    assertEquals(
        grandchildId,
        jdbc.queryForObject(
            "SELECT department_id FROM users WHERE id=?", Long.class, employeeUserId));
    String dept = token(DEPT);

    assertError(
        request("PATCH", status(deptUserId), dept, Map.of("enabled", false)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    success(request("PATCH", status(deptUserId), root, Map.of("enabled", false)), 200);
    assertError(request("GET", USERS, dept, null), 401, "SESSION_INVALID");
    assertError(login(DEPT), 401, "LOGIN_FAILED");
  }

  /** 原部门与目标部门都要在范围内，失败保留原归属、状态与角色。 */
  @Test
  @DisplayName("TC-R18 跨部门调动校验双范围并保留角色")
  void R18_MovesWithinDoubleScope() throws Exception {
    String root = token(ROOT);
    String dept = token(DEPT);

    success(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(personnelRoleId))),
        200);
    String employee = token(EMPLOYEE);
    assertError(
        request("PUT", department(employeeUserId), dept, Map.of("departmentId", childId)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    // 保留低级管理者的双范围移动场景，原同级人员不再允许局部管理者修改。
    jdbc.update("UPDATE roles SET management_level=2 WHERE id=?", personnelRoleId);
    jdbc.update(
        "UPDATE roles SET management_level=3 WHERE id=?",
        role(
            "t11-dept-higher",
            List.of(
                permissionIds.get("rbac.users.read"),
                permissionIds.get("rbac.users.department.write")),
            true));
    jdbc.update(
        "INSERT INTO user_roles(user_id,role_id) SELECT ?,id FROM roles WHERE"
            + " code='t11-dept-higher'",
        deptUserId);
    fixtureData().userRoles(deptUserId);
    assertEquals(grandchildId, currentDepartment(employee));
    JsonNode moved =
        success(
            request("PUT", department(employeeUserId), dept, Map.of("departmentId", childId)), 200);
    assertEquals(childId, moved.get("departmentId").asLong());
    assertStoredUser(moved, employeeUserId);
    assertEquals(List.of(personnelRoleId), longs(moved.get("roleIds")));
    assertEquals(childId, currentDepartment(employee));

    success(
        request("PUT", department(employeeUserId), dept, Map.of("departmentId", grandchildId)),
        200);
    assertEquals(grandchildId, currentDepartment(employee));
    assertEquals(
        grandchildId,
        jdbc.queryForObject(
            "SELECT department_id FROM users WHERE id=?", Long.class, employeeUserId));

    assertError(
        request("PUT", department(employeeUserId), dept, Map.of("departmentId", siblingId)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", department(employeeUserId), dept, Map.of("departmentId", 900000001L)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", department(employeeUserId), root, Map.of("departmentId", 900000001L)),
        404,
        "RESOURCE_NOT_FOUND");
    // 反向拉入外部人员同样失败。
    assertError(
        request("PUT", department(siblingUserId), dept, Map.of("departmentId", childId)),
        403,
        "MANAGEMENT_SCOPE_DENIED");

    assertEquals(
        grandchildId,
        jdbc.queryForObject(
            "SELECT department_id FROM users WHERE id=?", Long.class, employeeUserId));
    assertEquals(List.of(personnelRoleId), savedRoleIds(employeeUserId));
    assertEquals(
        siblingId,
        jdbc.queryForObject(
            "SELECT department_id FROM users WHERE id=?", Long.class, siblingUserId));
  }

  /** 使用原登录会话读取调动后的部门。 */
  private long currentDepartment(String token) throws Exception {
    return success(request("GET", ME, token, null), 200)
        .path("user").path("departmentId").asLong();
  }

  /** 部门管理员不能改自己或有效全局管理员，共同根自改仍受完整K约束。 */
  @Test
  @DisplayName("TC-R18 自保护与全局管理员保护")
  void R18_RejectsSelfAndGlobalAdministratorChanges() throws Exception {
    String dept = token(DEPT);
    assertError(
        request("PUT", userRoles(deptUserId), dept, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", department(deptUserId), dept, Map.of("departmentId", grandchildId)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", userRoles(rootUserId), dept, Map.of("ids", List.of())),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PATCH", status(rootUserId), dept, Map.of("enabled", false)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertEquals(List.of(personnelRoleId), savedRoleIds(deptUserId));

    // 共同根可以修改自己，且第二名完整管理者存在时允许撤权。
    String root = token(ROOT);

    success(request("PUT", userRoles(rootUserId), root, Map.of("ids", List.of())), 200);
    assertEquals(1, completeAdministrators());
  }

  /** 已删除目标的拒绝不能改变原部门、角色或当前身份。 */
  @Test
  @DisplayName("TC-R18 已删除的调入部门按范围外处理并保留原授权")
  void R18_RejectsDeletedDestination() throws Exception {
    String admin = token(ROOT);
    success(request("PUT", userRoles(employeeUserId), admin,
        Map.of("ids", List.of(personnelRoleId))), 200);
    String employee = token(EMPLOYEE);
    jdbc.update("INSERT INTO departments(code,name,parent_id,type,deleted)"
        + " VALUES('r09-removed','已删除目标',?,'PROJECT',1)", childId);
    long removed = jdbc.queryForObject(
        "SELECT id FROM departments WHERE code='r09-removed'", Long.class);
    assertError(
        request("PUT", department(employeeUserId), admin, Map.of("departmentId", removed)),
        403, "MANAGEMENT_SCOPE_DENIED");
    assertEquals(grandchildId, currentDepartment(employee));
    assertEquals(List.of(personnelRoleId), savedRoleIds(employeeUserId));
  }
}
