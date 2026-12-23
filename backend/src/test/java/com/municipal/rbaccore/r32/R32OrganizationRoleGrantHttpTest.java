package com.municipal.rbaccore.r32;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对可授角色、权限子集及目标归属。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R32OrganizationRoleGrantHttpTest extends OrganizationManagementHttpFixture {
  /** 无API映射不代表没有权限，普通员工角色不可越过跨系统权限子集。 */
  @Test
  @DisplayName("TC-R32 跨系统无API权限仍限制角色候选")
  void R32_AllSystemsSubset() {
    JsonNode response =
        call(HttpMethod.GET, USERS + "/4/assignable-roles?page=0&size=20", token(2), null)
            .getBody();
    assertNotNull(response);
    assertFalse(
        response.path("data").path("items").findValuesAsText("code").contains("employee"),
        response.toString());
    assertFalse(
        response.path("data").path("items").findValuesAsText("code").contains("custom"),
        response.toString());
  }

  /** 级别与权限子集叠加；自定义角色不冻结人员，但仍只能由管理员增删。 */
  @Test
  @DisplayName("TC-R32 自定义角色不冻结人员且不可由局部管理员撤回")
  void R32_GrantLevelAndCustomProtection() {
    String manager = token(2);
    jdbc.update("DELETE FROM role_permissions WHERE role_id=3");
    fixtureData().rolePermissions(3);
    assertEquals(
        403,
        call(HttpMethod.PUT, USERS + "/4/roles", manager, Map.of("ids", List.of(1)))
            .getStatusCode()
            .value());
    assertEquals(
        200,
        call(HttpMethod.PUT, USERS + "/4/roles", manager, Map.of("ids", List.of(2)))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.PUT, USERS + "/4/roles", manager, Map.of("ids", List.of()))
            .getStatusCode()
            .value());
    jdbc.update("DELETE FROM user_roles WHERE user_id=4");
    jdbc.update("INSERT INTO user_roles VALUES(4,4)");
    fixtureData().userRoles(4);
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=4");
    assertEquals(
        200,
        call(HttpMethod.PATCH, USERS + "/4/status", manager, Map.of("enabled", false))
            .getStatusCode()
            .value());
    assertEquals(
        200,
        call(HttpMethod.PUT, USERS + "/4/roles", token(1), Map.of("ids", List.of()))
            .getStatusCode()
            .value());
  }

  /** 原样保留项与增删项分别处理；伪造保留和非法删除必须整次回滚。 */
  @Test
  @DisplayName("TC-R32 锁后按角色差集校验，保留自定义角色时可调整普通角色")
  void R32_PreservedCustomRoleDoesNotBlockOtherChanges() {
    String manager = token(2);
    jdbc.update("DELETE FROM role_permissions WHERE role_id=3");
    fixtureData().rolePermissions(3);
    jdbc.update("INSERT INTO user_roles VALUES(4,4)");
    fixtureData().userRoles(4);
    JsonNode current =
        call(HttpMethod.GET, USERS + "/4/roles", manager, null).getBody().path("data");
    assertEquals("[4]", current.path("lockedRoleIds").toString());
    assertEquals(
        200,
        call(HttpMethod.PUT, USERS + "/4/roles", manager, Map.of("ids", List.of(4)))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.PUT, USERS + "/4/roles", manager, Map.of("ids", List.of(3)))
            .getStatusCode()
            .value());
    assertEquals(
        List.of(4L),
        jdbc.queryForList(
            "SELECT role_id FROM user_roles WHERE user_id=4 ORDER BY role_id", Long.class));
    assertEquals(
        200,
        call(HttpMethod.PUT, USERS + "/4/department", manager, Map.of("departmentId", 3))
            .getStatusCode()
            .value());
    assertEquals(
        200,
        call(HttpMethod.PUT, USERS + "/4/roles", token(1), Map.of("ids", List.of(3)))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.PUT, USERS + "/4/roles", manager, Map.of("ids", List.of(3, 4)))
            .getStatusCode()
            .value());
  }
}
