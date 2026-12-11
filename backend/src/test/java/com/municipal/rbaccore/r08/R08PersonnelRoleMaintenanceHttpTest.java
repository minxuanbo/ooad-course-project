package com.municipal.rbaccore.r08;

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

/** 核对人员角色读取与维护入口。 */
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
class R08PersonnelRoleMaintenanceHttpTest extends PersonnelManagementHttpFixture {
  /** 当前角色读取含停用项，跨部门查看仍保留不可撤回标记。 */
  @Test
  @DisplayName("TC-R08 跨范围读取当前角色并标记不可撤回")
  void R08_ReadsCurrentRolesAcrossDepartments() throws Exception {
    String root = token(ROOT);
    String dept = token(DEPT);
    JsonNode empty = success(request("GET", userRoles(employeeUserId), root, null), 200);
    assertStoredUser(empty.get("user"), employeeUserId);
    assertEquals(employeeUserId, empty.get("user").get("id").asLong());
    assertEquals(6, empty.get("user").size());
    assertEquals(grandchildId, empty.get("user").get("departmentId").asLong());
    assertTrue(empty.get("user").get("enabled").asBoolean());
    assertEquals(0, empty.get("roles").size());

    success(
        request("PUT", userRoles(employeeUserId), root, Map.of("ids", List.of(fullRoleId))), 200);
    JsonNode assigned = success(request("GET", userRoles(employeeUserId), dept, null), 200);
    assertEquals(1, assigned.get("roles").size());
    assertEquals("t11-full", assigned.get("roles").get(0).get("code").asText());
    assertEquals(10, assigned.get("roles").get(0).size());
    assertTrue(assigned.get("roles").get(0).get("enabled").asBoolean());
    long disabledRole =
        role("t11-current-disabled", List.of(permissionIds.get("rbac.users.read")), false);
    jdbc.update(
        "INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", employeeUserId, disabledRole);
    fixtureData().userRoles(employeeUserId);
    JsonNode retained = success(request("GET", userRoles(employeeUserId), dept, null), 200);
    assertEquals(2, retained.get("roles").size());
    assertFalse(retained.get("roles").get(1).get("enabled").asBoolean());

    jdbc.update(
        "INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", siblingUserId, disabledRole);
    fixtureData().userRoles(siblingUserId);
    JsonNode sibling = success(request("GET", userRoles(siblingUserId), dept, null), 200);
    assertEquals(siblingUserId, sibling.path("user").path("id").asLong());
    assertEquals(List.of(disabledRole), longs(sibling.path("lockedRoleIds")));
    assertEquals(disabledRole, sibling.path("roles").get(0).path("id").asLong());
    assertError(request("GET", userRoles(900000001L), root, null), 404, "RESOURCE_NOT_FOUND");
    assertError(request("GET", userRoles(900000001L), dept, null), 404, "RESOURCE_NOT_FOUND");
  }

  /** 当身份、权限或目标范围不满足时，不能先用非法输入返回400。 */
  @Test
  @DisplayName("TC-R08 人员接口先验证身份权限及目标范围再解析请求")
  void R08_ChecksAccessBeforeInvalidInput() throws Exception {
    assertError(
        request("PATCH", status(employeeUserId), null, Map.of()), 401, "AUTHENTICATION_REQUIRED");
    long readerRole = role("t11-reader", List.of(permissionIds.get("rbac.users.read")), true);
    account("t11-reader", childId, List.of(readerRole));
    assertError(
        request(
            "PUT", userRoles(employeeUserId), token("t11-reader"), Map.of("ids", List.of(1L, 1L))),
        403,
        "PERMISSION_DENIED");
    String dept = token(DEPT);
    assertError(
        request("PUT", userRoles(siblingUserId), dept, Map.of("ids", List.of(1L, 1L))),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("PUT", department(deptUserId), dept, Map.of()), 403, "MANAGEMENT_SCOPE_DENIED");
  }
}
