package com.municipal.rbaccore.r28;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** 验证外部身份角色和权限投影只反映当前应用的有效授权。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174"
    })
@ActiveProfiles("core-resource-test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R28ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  private static final String ROLE_LIST = "/api/roles";
  private static final String ROOT_DEPARTMENT = "/api/departments/1";
  private static final String COURSE_PERMISSION = "/api/permissions/103";
  private static final String ROLE_GRANTS = "/api/roles/%d/permissions";

  /** 部门角色可贡献本应用的有效权限。 */
  @Test
  @DisplayName("TC-R28 部门角色选权后原会话获得对应短码")
  void R28_DepartmentRoleContributesPermission() {
    String admin = adminLogin();
    long role =
        request(
                ROLE_LIST,
                HttpMethod.POST,
                admin,
                Map.of("code", "shared-term-reviewer", "name", "学期审核", "type", "DEPARTMENT_CUSTOM"),
                201)
            .path("data")
            .path("id")
            .asLong();
    String selected = ROLE_GRANTS.formatted(role);
    request(selected, HttpMethod.PUT, admin, Map.of("ids", List.of(101L)), 200);
    request(
        ROOT_DEPARTMENT,
        HttpMethod.PATCH,
        admin,
        Map.of("roleId", role, "roleAllowed", true),
        204);
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(2L, role)), 200);
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id=103");
    fixtureData().rolePermissions(2);

    String token = courseLogin();
    assertFalse(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    assertTrue(
        request(ME, HttpMethod.GET, token, null, 200)
            .path("roles")
            .valueStream()
            .anyMatch(value -> "shared-term-reviewer".equals(value.asText())));
    request(selected, HttpMethod.PUT, admin, Map.of("ids", List.of(101L, 103L)), 200);
    assertTrue(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
  }

  /** 历史跨应用关系可被管理员发现，但该短码在修复前不能授予外部应用。 */
  @Test
  @DisplayName("TC-R28 旧库同时含本应用和跨应用映射时不导出短码")
  void R28_DoesNotExportPartiallyInvalidLegacyMapping() {
    String admin = adminLogin();
    String token = courseLogin();
    assertTrue(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update(
        "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
            + " VALUES(109,3,'POST','/other-terms',1)");
    jdbc.update("INSERT INTO permission_apis(permission_id,api_id) VALUES(103,109)");

    assertFalse(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    assertFalse(request(ME, HttpMethod.GET, token, null, 200).path("permissionApis").has("TC"));
    assertEquals(
        "[100,109]",
        request(PERMISSION_APIS, HttpMethod.GET, admin, null, 200)
            .path("data")
            .path("ids")
            .toString());

    request(COURSE_PERMISSION, HttpMethod.PATCH, admin, Map.of("enabled", true), 200);
    assertEquals(
        List.of(100L, 109L),
        jdbc.queryForList(
            "SELECT api_id FROM permission_apis WHERE permission_id=103 ORDER BY api_id",
            Long.class));

    request(PERMISSION_APIS, HttpMethod.PUT, admin, Map.of("ids", List.of(100L)), 200);
    assertEquals(
        List.of(100L),
        jdbc.queryForList(
            "SELECT api_id FROM permission_apis WHERE permission_id=103 ORDER BY api_id",
            Long.class));
    assertTrue(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
  }

  /** 新登记应用无须更改代码；角色码和权限码均来自数据，令牌受众不能跨应用。 */
  @Test
  @DisplayName("TC-R28 任意登记应用的身份角色权限与即时停用")
  void R28_RegisteredApplicationIsGeneric() {
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(300,3,'LOGIN','登录','BUTTON',1)");
    fixtureData().role(7L, "student", "学生", "GLOBAL_CUSTOM", null, null, null);
    jdbc.update("INSERT INTO role_permissions VALUES(7,300)");
    fixtureData().rolePermissions(7);
    jdbc.update("INSERT INTO user_roles VALUES(3,7)");
    fixtureData().userRoles(3);
    String token =
        request(
                LOGIN,
                HttpMethod.POST,
                null,
                Map.of(
                    "username",
                    "r26-unassigned",
                    "password",
                    PASSWORD,
                    "systems",
                    List.of("unapproved")),
                200)
            .path("accessToken")
            .asText();
    JsonNode me = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("student", me.path("roles").get(0).asText());
    assertEquals("LOGIN", me.path("permissions").get(0).asText());
    jdbc.update("DELETE FROM user_roles WHERE user_id=3 AND role_id=7");
    fixtureData().userRoles(3);
    request(ME, HttpMethod.GET, token, null, 403);
  }

  /** 角色重叠贡献同一短码时只输出一次，已登录会话读到最新的应用内事实。 */
  @Test
  @DisplayName("TC-R28 外部权限按应用隔离，重叠授权去重后仍随最后一条来源撤回")
  void R28_ProjectsCurrentApplicationAndDeduplicatesRoleSources() {
    fixtureData().role(4L, "other-app-role", "其他应用角色", "GLOBAL_CUSTOM", null, null, null);
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(2,3),(2,4)");
    fixtureData().userRoles(2);
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(109,3,'TC','其他应用同码','API',1)");
    jdbc.update(
        "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
            + " VALUES(109,3,'GET','/other-terms',1)");
    jdbc.update("INSERT INTO permission_apis(permission_id,api_id) VALUES(109,109)");
    jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(3,103),(4,109)");
    fixtureData().rolePermissions(3, 4);

    String token = courseLogin();
    JsonNode initial = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("2", initial.path("subject").asText());
    assertEquals("course-project-management", initial.path("system").asText());
    assertEquals("[\"r26-course\",\"r26-ordinary\"]", initial.path("roles").toString());
    long matchingPermissions = 0;
    for (JsonNode value : initial.path("permissions")) {
      if (value.asText().equals("TC")) matchingPermissions++;
    }
    assertEquals(1L, matchingPermissions);
    JsonNode api = initial.path("permissionApis").path("TC");
    assertEquals(1, api.size());
    assertEquals("POST", api.get(0).path("method").asText());
    assertEquals("/terms", api.get(0).path("path").asText());

    jdbc.update("UPDATE roles SET name='改名后显示名' WHERE id=3");
    assertEquals(initial, request(ME, HttpMethod.GET, token, null, 200));
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id=103");
    fixtureData().rolePermissions(2);
    assertTrue(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=3");
    JsonNode revoked = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("[\"r26-course\"]", revoked.path("roles").toString());
    assertFalse(revoked.path("permissionApis").has("TC"));
    assertFalse(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
  }
}
