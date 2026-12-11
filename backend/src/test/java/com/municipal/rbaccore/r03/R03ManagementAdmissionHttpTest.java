package com.municipal.rbaccore.r03;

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
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 核对管理端登录资格和本人身份。 */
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
class R03ManagementAdmissionHttpTest extends ManagementHttpFixture {
  /** 工号和手机号两个入口均要求显式授予管理端登录资格。 */
  @Test
  @DisplayName("TC-R03 无管理登录权的员工从工号或手机号入口均被拒绝")
  void R03_ManagementAdmissionRequiresPermission() throws Exception {
    String ordinaryPhone =
        fixturePhone("SG010000");
    for (String account : List.of("SG010000", ordinaryPhone)) {
      ResponseEntity<String> response =
          request("POST", LOGIN, null, Map.of("account", account, "password", PASSWORD));
      assertEquals(403, response.getStatusCode().value());
      assertEquals("MANAGEMENT_ACCESS_DENIED", body(response).get("code").asText());
      assertTrue(body(response).get("data").isNull());
      assertOneLog(response, "LOGIN_FAILED", false);
    }
  }

  /** 外系统相同模板、无角色与仅父菜单都不能获得本系统管理准入。 */
  @Test
  @DisplayName("TC-R03 外系统同路径与父菜单不能越过RBAC登录边界")
  void R03_RejectsExternalAndNavigationOnlyRoles() throws Exception {
    long account = fixture("t05-no-access", null, null, PASSWORD);
    long menuRole = createRole("t05-menu-only", "rbac.workspace");
    long externalSystem = 0;
    long externalRole = 0;
    try {
      assertEquals(
          403,
          request("POST", LOGIN, null, Map.of("account", "t05-no-access", "password", PASSWORD))
              .getStatusCode()
              .value());
      jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", account, menuRole);
      fixtureData().userRoles(account);
      assertEquals(
          403,
          request("POST", LOGIN, null, Map.of("account", "t05-no-access", "password", PASSWORD))
              .getStatusCode()
              .value());
      jdbc.update("INSERT INTO systems(code,name,enabled) VALUES('t05-other','系统管理后台',1)");
      externalSystem =
          jdbc.queryForObject("SELECT id FROM systems WHERE code='t05-other'", Long.class);
      jdbc.update(
          "INSERT INTO permissions(system_id,code,name,type,enabled)"
              + " VALUES(?,'other.users','其他系统人员','BUTTON',1)",
          externalSystem);
      jdbc.update(
          "INSERT INTO api_resources(system_id,http_method,path_template,enabled)"
              + " VALUES(?,'GET','/api/users',1)",
          externalSystem);
      long permission =
          jdbc.queryForObject(
              "SELECT id FROM permissions WHERE system_id=?", Long.class, externalSystem);
      long api =
          jdbc.queryForObject(
              "SELECT id FROM api_resources WHERE system_id=?", Long.class, externalSystem);
      jdbc.update("INSERT INTO permission_apis(permission_id,api_id) VALUES(?,?)", permission, api);
      fixtureData().role(null, "t05-external", "系统管理员", "GLOBAL_CUSTOM", null, null, null);
      externalRole =
          jdbc.queryForObject("SELECT id FROM roles WHERE code='t05-external'", Long.class);
      jdbc.update(
          "INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)",
          externalRole,
          permission);
      fixtureData().rolePermissions(externalRole);
      jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", account, externalRole);
      fixtureData().userRoles(account);
      assertEquals(
          403,
          request("POST", LOGIN, null, Map.of("account", "t05-no-access", "password", PASSWORD))
              .getStatusCode()
              .value());
    } finally {
      removeFixture(account);
      removeRole(menuRole);
      if (externalRole != 0) removeRole(externalRole);
      if (externalSystem != 0) {
        jdbc.update(
            "DELETE FROM permission_apis WHERE permission_id IN (SELECT id FROM permissions WHERE"
                + " system_id=?)",
            externalSystem);
        jdbc.update("DELETE FROM permissions WHERE system_id=?", externalSystem);
        jdbc.update("DELETE FROM api_resources WHERE system_id=?", externalSystem);
        jdbc.update("DELETE FROM systems WHERE id=?", externalSystem);
      }
    }
  }
}
