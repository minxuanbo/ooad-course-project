package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对有效授权链及当前账号状态对受控操作的影响。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-runtime-test",
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true"
    })
@ActiveProfiles("core-http-test")
@Import(ManagementHttpFixture.Fixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class R05ManagementAuthorizationHttpTest extends ManagementHttpFixture {
  /** 人员查询的请求参数不能先于管理身份和当前API权限判定。 */
  @Test
  @DisplayName("TC-R05 人员查询先验证登录和实际读取权，再校验分页参数")
  void R05_PersonnelListChecksAccessBeforeInvalidPagination() throws Exception {
    String invalidPage = USERS + "?size=0";
    long account = fixture("t05-denied-list", null, null, PASSWORD);
    long role = createRole("t05-login-only-list", "rbac.login");
    try {
      jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", account, role);
      fixtureData().userRoles(account);
      String noRead = token("t05-denied-list", PASSWORD);
      assertEquals(401, request("GET", invalidPage, null, null).getStatusCode().value());
      ResponseEntity<String> denied = request("GET", invalidPage, noRead, null);
      assertEquals(403, denied.getStatusCode().value());
      String requestId = denied.getHeaders().getFirst("X-Request-Id");
      assertNotNull(requestId);
      assertEquals(
          1,
          jdbc.queryForObject(
              "SELECT count(*) FROM authorization_logs WHERE request_id=?"
                  + " AND event_type='AUTHORIZATION' AND http_status=403 AND allowed=0"
                  + " AND reason='PERMISSION_DENIED'",
              Integer.class,
              requestId));
      String admin = token("admin", ADMIN_PASSWORD);
      assertEquals(400, request("GET", invalidPage, admin, null).getStatusCode().value());
    } finally {
      removeFixture(account);
      removeRole(role);
    }
  }

  /** 撤回管理准入后，本人查询、管理请求和再次登录均按当前授权拒绝。 */
  @Test
  @DisplayName("TC-R05 角色撤回与名称变化不绕过实际授权")
  void R05_UsesCurrentPermissionsRatherThanRoleNames() throws Exception {
    String token = token(departmentManager, PASSWORD);
    long roleId =
        jdbc.queryForObject(
            "SELECT role_id FROM user_roles WHERE user_id=?", Long.class, departmentManagerId);
    try {
      jdbc.update("UPDATE roles SET name='任意改名' WHERE id=?", roleId);
      assertEquals(200, request("GET", USERS, token, null).getStatusCode().value());
      jdbc.update("DELETE FROM user_roles WHERE user_id=?", departmentManagerId);
      fixtureData().userRoles(departmentManagerId);
      assertEquals(403, request("GET", ME, token, null).getStatusCode().value());
      assertEquals(403, request("GET", PERMISSIONS, token, null).getStatusCode().value());
      assertEquals(403, request("GET", USERS, token, null).getStatusCode().value());
      assertEquals(
          403,
          request("POST", LOGIN, null, Map.of("account", departmentManager, "password", PASSWORD))
              .getStatusCode()
              .value());
    } finally {
      jdbc.update(
          "INSERT IGNORE INTO user_roles(user_id,role_id) VALUES(?,?)",
          departmentManagerId,
          roleId);
      fixtureData().userRoles(departmentManagerId);
      jdbc.update("UPDATE roles SET name='部门经理' WHERE id=?", roleId);
    }
  }

  /** 同API的多个权限按OR合并，任一启用链失效须立即重新计算。 */
  @Test
  @DisplayName("TC-R05 多权限OR及用户角色权限API系统启停实时生效")
  void R05_RecomputesEnabledChainsAndOrMappings() throws Exception {
    long account = fixture("t05-chain", null, null, PASSWORD);
    long role = createRole("t05-chain-role", "rbac.users.read");
    jdbc.update(
        "INSERT INTO role_permissions SELECT ?,id FROM permissions WHERE code='rbac.login'", role);
    fixtureData().rolePermissions(role);
    long alternative = 0;
    try {
      jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", account, role);
      fixtureData().userRoles(account);
      String token = token("t05-chain", PASSWORD);
      jdbc.update(
          "INSERT INTO permissions(system_id,code,name,type,enabled) SELECT"
              + " id,'t05.alternative','备用查询','BUTTON',1 FROM systems WHERE code='rbac'");
      alternative =
          jdbc.queryForObject(
              "SELECT id FROM permissions WHERE code='t05.alternative'", Long.class);
      long api =
          jdbc.queryForObject(
              "SELECT id FROM api_resources WHERE http_method='GET' AND path_template='/api/users'",
              Long.class);
      jdbc.update(
          "INSERT INTO permission_apis(permission_id,api_id) VALUES(?,?)", alternative, api);
      jdbc.update(
          "INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)", role, alternative);
      fixtureData().rolePermissions(role);
      jdbc.update(
          "UPDATE permissions SET enabled=0 WHERE code IN ('rbac.users.read','rbac.workspace')");
      assertEquals(200, request("GET", USERS, token, null).getStatusCode().value());
      jdbc.update("UPDATE permissions SET enabled=0 WHERE id=?", alternative);
      assertEquals(403, request("GET", USERS, token, null).getStatusCode().value());
      jdbc.update("UPDATE permissions SET enabled=1 WHERE id=?", alternative);
      for (String sql :
          List.of(
              "UPDATE roles SET enabled=? WHERE code='t05-chain-role'",
              "UPDATE api_resources SET enabled=? WHERE http_method='GET' AND"
                  + " path_template='/api/users'",
              "UPDATE systems SET enabled=? WHERE code='rbac'")) {
        jdbc.update(sql, false);
        assertEquals(403, request("GET", USERS, token, null).getStatusCode().value());
        jdbc.update(sql, true);
        assertEquals(200, request("GET", USERS, token, null).getStatusCode().value());
      }
      assertEquals(
          0, body(request("GET", USERS + "?q=%25", token, null)).get("data").get("total").asLong());
      assertEquals(
          0, body(request("GET", USERS + "?q=_", token, null)).get("data").get("total").asLong());
    } finally {
      jdbc.update("UPDATE systems SET enabled=1 WHERE code='rbac'");
      jdbc.update(
          "UPDATE api_resources SET enabled=1 WHERE http_method='GET' AND"
              + " path_template='/api/users'");
      jdbc.update(
          "UPDATE permissions SET enabled=1 WHERE code IN ('rbac.users.read','rbac.workspace')");
      removeFixture(account);
      removeRole(role);
      if (alternative != 0) {
        jdbc.update("DELETE FROM permission_apis WHERE permission_id=?", alternative);
        jdbc.update("DELETE FROM permissions WHERE id=?", alternative);
      }
    }
  }
}
