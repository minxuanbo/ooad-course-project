package com.municipal.rbaccore.r06;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationManagementContractFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 验证本人权限查询仅返回当前有效授权链。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R06ApplicationManagementContractTest extends ApplicationManagementContractFixture {
  private static final String USER_LIST = "/api/users";
  private static final String CURRENT_ACCOUNT = "/api/me";

  /** 直接核对本人权限响应，逐个断开有效链并恢复，子权限不补授父菜单。 */
  @Test
  @DisplayName("TC-R06 本人权限逐项排除停用角色权限API及应用")
  void R06_ExcludeInactivePermissionChains() {
    String admin = token(1);
    long permission =
        jdbc.queryForObject("SELECT id FROM permissions WHERE code='rbac.users.read'", Long.class);
    long api =
        jdbc.queryForObject(
            "SELECT api_id FROM permission_apis WHERE permission_id=?", Long.class, permission);
    // 停用权限本身从有效权限并集移除；停用其API只影响实际路由，仍在有效权限并集中保留。
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=?", permission);
    assertFalse(ids(admin).contains(permission));
    jdbc.update("UPDATE permissions SET enabled=1 WHERE id=?", permission);
    assertTrue(ids(admin).contains(permission));
    assertTrue(route(admin, USER_LIST));
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=?", api);
    assertFalse(route(admin, USER_LIST));
    assertTrue(ids(admin).contains(permission));
    jdbc.update("UPDATE api_resources SET enabled=1 WHERE id=?", api);
    assertTrue(route(admin, USER_LIST));
    jdbc.update("DELETE FROM role_permissions WHERE role_id=1 AND permission_id=?", permission);
    jdbc.update("INSERT INTO role_permissions VALUES(4,?)", permission);
    jdbc.update("INSERT INTO user_roles VALUES(1,4)");
    fixtureData().userRoles(1);
    fixtureData().rolePermissions(1, 4);
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=4");
    assertFalse(ids(admin).contains(permission));
    jdbc.update("INSERT INTO role_permissions VALUES(1,?)", permission);
    fixtureData().rolePermissions(1);
    assertTrue(ids(admin).contains(permission));
    jdbc.update("UPDATE roles SET enabled=1 WHERE id=4");
    jdbc.update("UPDATE systems SET enabled=0 WHERE id=1");
    assertEquals(403, call(HttpMethod.GET, MY_PERMISSIONS, admin, null).getStatusCode().value());
    jdbc.update("UPDATE systems SET enabled=1 WHERE id=1");
    assertTrue(ids(admin).contains(permission));
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(800,1,'unassigned.parent','未授父菜单','MENU',1)");
    jdbc.update("UPDATE permissions SET parent_id=800 WHERE id=?", permission);
    assertTrue(ids(admin).contains(permission));
    assertFalse(ids(admin).contains(800L));
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=800");
    assertTrue(ids(admin).contains(permission));
  }

  /** 本人身份当前实际路由用于核对API停用对可执行能力的影响。 */
  private boolean route(String token, String path) {
    ResponseEntity<JsonNode> response = call(HttpMethod.GET, CURRENT_ACCOUNT, token, null);
    assertEquals(200, response.getStatusCode().value());
    for (JsonNode route : response.getBody().path("data").path("user").path("routes")) {
      if (route.get("method").asText().equals("GET") && route.get("path").asText().equals(path))
        return true;
    }
    return false;
  }

  /** 响应只比较稳定权限ID，不以API通拒代替过滤断言。 */
  private java.util.Set<Long> ids(String token) {
    ResponseEntity<JsonNode> response = call(HttpMethod.GET, MY_PERMISSIONS, token, null);
    assertEquals(200, response.getStatusCode().value());
    java.util.Set<Long> ids = new java.util.HashSet<>();
    response
        .getBody()
        .path("data")
        .path("permissions")
        .forEach(item -> ids.add(item.path("id").asLong()));
    return ids;
  }
}
