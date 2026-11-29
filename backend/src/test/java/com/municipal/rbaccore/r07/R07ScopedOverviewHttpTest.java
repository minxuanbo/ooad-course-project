package com.municipal.rbaccore.r07;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对管理子树及总览统计范围。 */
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

  /** 局部总览包含直属与下级的启停统计，排除父级和兄弟分支。 */
  @Test
  @DisplayName("TC-R07 范围总览排除父级和兄弟分支")
  void R07_OverviewKeepsDepartmentScope() {
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id,type)"
            + " VALUES(4,'sibling','同级部门',1,'DEPARTMENT')");
    jdbc.update(
        "INSERT INTO users(id,username,password_hash,name,department_id,enabled)"
            + " SELECT 5,'stage4-outside',password_hash,'范围外人员',4,1 FROM users WHERE id=1");
    jdbc.update("UPDATE users SET department_id=3, enabled=0 WHERE id=4");
    ResponseEntity<JsonNode> response = call(HttpMethod.GET, OVERVIEW, token(2), null);
    assertEquals(200, response.getStatusCode().value());
    JsonNode summary = response.getBody().path("data");
    assertEquals(2, summary.path("departmentId").asInt());
    assertEquals(2, summary.path("totalDepartments").asInt());
    assertEquals(3, summary.path("totalUsers").asInt());
    assertEquals(2, summary.path("enabledUsers").asInt());
    assertEquals(1, summary.path("disabledUsers").asInt());
    JsonNode distribution = summary.path("distribution");
    assertEquals(1, distribution.size());
    assertEquals(3, distribution.get(0).path("id").asInt());
    assertEquals(1, distribution.get(0).path("directUsers").asInt());
    assertEquals(1, distribution.get(0).path("totalUsers").asInt());
  }
}
