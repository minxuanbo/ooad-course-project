package com.municipal.rbaccore.r07;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对公司总览和部门目录的读取口径。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R07ScopedOverviewHttpTest extends OrganizationManagementHttpFixture {
  /** 组织目录按父子链汇总直属及累计人数。 */
  @Test
  @DisplayName("TC-R07 部门累计人数按直属和直接子树聚合")
  void R07_DirectoryCountsEachPersonOnce() {
    String admin = token(1);
    JsonNode tree = call(HttpMethod.GET, DEPARTMENTS, admin, null).getBody().path("data");
    assertEquals(4, tree.get(0).path("totalUsers").asInt());
    assertEquals(1, tree.get(0).path("directUsers").asInt());
    assertEquals(3, tree.get(1).path("totalUsers").asInt());
    assertEquals(3, tree.get(1).path("directUsers").asInt());
    assertEquals(0, tree.get(2).path("totalUsers").asInt());
  }

  /** 有总览读取权的局部账号也能看到公司根及其他部门的统计。 */
  @Test
  @DisplayName("TC-R07 总览读取全公司并分别累计启停人员")
  void R07_OverviewReadsCompany() {
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id,type)"
            + " VALUES(4,'sibling','同级部门',1,'DEPARTMENT')");
    String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id=1", String.class);
    fixtureData().user(5L, "stage4-outside", hash, "范围外人员", null, null, 4, true);
    jdbc.update("UPDATE users SET department_id=3, enabled=0 WHERE id=4");
    fixtureData().person(4);
    ResponseEntity<JsonNode> response = call(HttpMethod.GET, OVERVIEW, token(2), null);
    assertEquals(200, response.getStatusCode().value());
    JsonNode summary = response.getBody().path("data");
    assertEquals(1, summary.path("departmentId").asInt());
    assertEquals(4, summary.path("totalDepartments").asInt());
    assertEquals(5, summary.path("totalUsers").asInt());
    assertEquals(4, summary.path("enabledUsers").asInt());
    assertEquals(1, summary.path("disabledUsers").asInt());
    JsonNode distribution = summary.path("distribution");
    assertEquals(2, distribution.size());
    assertEquals(2, distribution.get(0).path("id").asInt());
    assertEquals(2, distribution.get(0).path("directUsers").asInt());
    assertEquals(3, distribution.get(0).path("totalUsers").asInt());
    assertEquals(4, distribution.get(1).path("id").asInt());
    assertEquals(1, distribution.get(1).path("totalUsers").asInt());
    assertFalse(distribution.get(1).path("canEdit").asBoolean());
  }

  /** 保留登录权，去掉角色中所有能到达总览的映射，避免多来源干扰。 */
  @Test
  @DisplayName("TC-R07 可登录但缺少总览读取权时拒绝统计并记录一次审计")
  void R07_DeniesOverviewWithoutRoute() {
    int removed = jdbc.update(
        "DELETE rp FROM role_permissions rp JOIN permission_apis pa"
            + " ON pa.permission_id=rp.permission_id JOIN api_resources a ON a.id=pa.api_id"
            + " WHERE rp.role_id=2 AND a.http_method='GET' AND a.path_template=?", OVERVIEW);
    assertTrue(removed > 0);
    fixtureData().rolePermissions(2);
    ResponseEntity<JsonNode> denied = call(HttpMethod.GET, OVERVIEW, token(2), null);
    assertEquals(403, denied.getStatusCode().value());
    assertEquals("PERMISSION_DENIED", denied.getBody().path("code").asText());
    assertTrue(denied.getBody().path("data").isNull());
    Document audit = auditOne(denied.getHeaders().getFirst("X-Request-Id"));
    assertEquals(OVERVIEW, audit.getString("request_path"));
    assertEquals(false, audit.getBoolean("allowed"));
    assertEquals(403, audit.getInteger("http_status"));
  }
}
