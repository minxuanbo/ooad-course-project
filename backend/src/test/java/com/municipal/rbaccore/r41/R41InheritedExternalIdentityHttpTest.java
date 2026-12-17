package com.municipal.rbaccore.r41;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

/** 验证课程受众身份读取继承的权限，同时只公开实际持有的角色编码。 */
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
class R41InheritedExternalIdentityHttpTest extends ExternalIdentityContractFixture {
  private static final String AUTHORITIES = "/auth/api-permissions";
  /** 命令只在 RBAC 配置权限层次，课程身份号和业务档案接口仍由应用使用。 */
  @Test
  @DisplayName("TC-R41 继承课程 LOGIN 和 API，仅导出直接持有的角色身份")
  void R41_ApplicationLoginAndApiStayBoundToCurrentGraph() {
    String admin = adminLogin();
    long alias =
        request(
                "/api/roles",
                HttpMethod.POST,
                admin,
                Map.of("code", "course-inheritor", "name", "应用权限继承"),
                201)
            .path("data")
            .path("id")
            .asLong();
    String parents = "/api/roles/" + alias + "/parents";
    request(parents, HttpMethod.PUT, admin, Map.of("ids", List.of(2L)), 200);
    request(USER_ROLES, HttpMethod.PUT, admin, Map.of("ids", List.of(alias)), 200);
    jdbc.update(
        "UPDATE api_operations SET requires_permission=1, permission_roles=?"
            + " WHERE system_id=2 AND operation_id='createTerm'",
        "[\"r29-course\"]");
    String token = courseLogin();
    JsonNode identity = request(ME, HttpMethod.GET, token, null, 200);
    assertEquals("2", identity.path("subject").asText());
    assertEquals(
        List.of("course-inheritor"),
        identity.path("roles").valueStream().map(JsonNode::asText).toList());
    assertTrue(identity.path("permissionApis").has("TC"));
    assertEquals(
        List.of("TC", "TCM", "TD", "TE"),
        request(AUTHORITIES, HttpMethod.GET, token, null, 200)
            .path("operationIds").valueStream().map(JsonNode::asText).toList());
    assertTrue(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    assertTrue(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    request("/api/roles/2/permissions", HttpMethod.PUT, admin, Map.of("ids", List.of(100L)), 200);
    assertFalse(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    assertFalse(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    long rbacOnly =
        request(
                "/api/roles",
                HttpMethod.POST,
                admin,
                Map.of("code", "r41-rbac-only", "name", "仅权限管理系统角色"),
                201)
            .path("data")
            .path("id")
            .asLong();
    long rbacPermission =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE system_id=1 AND code='rbac.users.read'", Long.class);
    request(
        "/api/roles/" + rbacOnly + "/permissions",
        HttpMethod.PUT,
        admin,
        Map.of("ids", List.of(rbacPermission)),
        200);
    request(parents, HttpMethod.PUT, admin, Map.of("ids", List.of(2L, rbacOnly)), 200);
    jdbc.update(
        "UPDATE api_operations SET permission_roles=?"
            + " WHERE system_id=2 AND operation_id='createTerm'",
        "[\"r41-rbac-only\"]");
    assertTrue(
        request(API_AUTHORITY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean(),
        "仅有其他应用权限的父角色不能触发课程 API 的条件门禁");
    assertFalse(
        request(PERMISSION_QUERY, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());

    request(parents, HttpMethod.PUT, admin, Map.of("ids", List.of()), 200);
    request(ME, HttpMethod.GET, token, null, 403);
  }
}
