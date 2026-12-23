package com.municipal.rbaccore.r14;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对组织层级和部门维护规则。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R14DepartmentMaintenanceHttpTest extends OrganizationManagementHttpFixture {
  private static final String ROLE_LIST = "/api/roles";
  private static final String AVAILABLE_ROLES = "/api/roles?availableToDepartmentId=3";

  /** 软删除空节点清理该节点的可用关系，其他部门和共享定义仍存在。 */
  @Test
  @DisplayName("TC-R14 空部门删除只清理本节点的角色配置")
  void R14_DeletesOnlyEmptyDepartmentRoleRules() {
    String admin = token(1);
    ResponseEntity<JsonNode> created = call(HttpMethod.POST, ROLE_LIST, admin,
        Map.of("code", "empty-auditor", "name", "共享审计员", "type", "DEPARTMENT_CUSTOM"));
    assertEquals(201, created.getStatusCode().value());
    long role = created.getBody().path("data").path("id").asLong();
    for (int department : List.of(2, 3)) {
      assertEquals(204, call(HttpMethod.PATCH, DEPARTMENTS + "/" + department, admin,
          Map.of("roleId", role, "roleAllowed", true)).getStatusCode().value());
    }
    assertEquals(200, call(HttpMethod.DELETE, DEPARTMENTS + "/3", admin, null)
        .getStatusCode().value());
    assertEquals(List.of(2L), jdbc.queryForList(
        "SELECT department_id FROM role_department_rules WHERE role_id=?", Long.class, role));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM roles WHERE id=?", Integer.class, role));
    assertEquals(404, call(HttpMethod.GET, AVAILABLE_ROLES, admin, null)
        .getStatusCode().value());
  }

  /** 显式空值也不能混入另一个部门补丁分支。 */
  @Test
  @DisplayName("TC-R14 改名请求夹带空角色字段时整体拒绝")
  void R14_RejectsNullFieldsFromAnotherPatch() {
    String admin = token(1);
    String before = jdbc.queryForObject("SELECT name FROM departments WHERE id=2", String.class);
    JsonNode body = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()
        .put("name", "不应写入的名称")
        .putNull("roleId");
    ResponseEntity<JsonNode> response = call(HttpMethod.PATCH, DEPARTMENTS + "/2", admin, body);
    assertEquals(400, response.getStatusCode().value());
    assertEquals("INVALID_ARGUMENT", response.getBody().path("code").asText());
    assertEquals(before,
        jdbc.queryForObject("SELECT name FROM departments WHERE id=2", String.class));
  }

  /** 所有父子类型逐项通过真实HTTP核对，不只验证一种非法组合。 */
  @Test
  @DisplayName("TC-R14 部门父子类型矩阵和可信根改名通过真实MySQL验证")
  void R14_DepartmentTypeMatrixAndRootRename() {
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id,type)"
            + " VALUES(10,'company','样例分公司',1,'COMPANY')");
    String admin = token(1);
    Map<Long, List<String>> permitted =
        Map.of(
            1L,
            List.of("COMPANY", "DEPARTMENT", "PROJECT"),
            10L,
            List.of("DEPARTMENT", "PROJECT"),
            2L,
            List.of("PROJECT"),
            3L,
            List.of());
    for (long parent : List.of(1L, 10L, 2L, 3L)) {
      for (String type : List.of("HEADQUARTERS", "COMPANY", "DEPARTMENT", "PROJECT")) {
        ResponseEntity<JsonNode> response =
            call(
                HttpMethod.POST,
                DEPARTMENTS,
                admin,
                Map.of("parentId", parent, "name", "组合-" + parent + "-" + type, "type", type));
        boolean allowed = permitted.get(parent).contains(type);
        assertEquals(
            allowed ? 200 : 400,
            response.getStatusCode().value(),
            parent + "/" + type + ":" + response.getBody());
        if (allowed)
          assertEquals(parent, response.getBody().path("data").path("parentId").asLong());
        else assertEquals("DEPARTMENT_TYPE_INVALID", response.getBody().path("code").asText());
      }
    }
    assertEquals(
        200,
        call(HttpMethod.PATCH, DEPARTMENTS + "/1", admin, Map.of("name", "总公司新名称"))
            .getStatusCode()
            .value());
    assertEquals(
        "总公司",
        jdbc.queryForObject(
            "SELECT source_key FROM import_sources WHERE department_id=1", String.class));
    assertEquals(
        "总公司新名称", jdbc.queryForObject("SELECT name FROM departments WHERE id=1", String.class));
    assertEquals(
        "DEPARTMENT_NOT_EMPTY",
        call(HttpMethod.DELETE, DEPARTMENTS + "/10", admin, null).getBody().path("code").asText());
  }

  /** 拥有实际API仍不能跳过人员级别和直属根条件。 */
  @Test
  @DisplayName("TC-R14 普通员工获部门API仍不能写，非根五级人员仍保护本人部门")
  void R14_ApiPermissionDoesNotReplaceManagerQualification() {
    jdbc.update(
        "INSERT IGNORE INTO role_permissions(role_id,permission_id) SELECT 3,id FROM permissions"
            + " WHERE system_id=1");
    fixtureData().rolePermissions(3);
    String employee = token(4);
    JsonNode tree = call(HttpMethod.GET, DEPARTMENTS, employee, null).getBody().path("data");
    assertFalse(tree.isEmpty());
    for (JsonNode node : tree) {
      assertFalse(node.path("canCreate").asBoolean());
      assertFalse(node.path("canEdit").asBoolean());
      assertFalse(node.path("canDelete").asBoolean());
    }
    assertEquals(
        403,
        call(
                HttpMethod.POST,
                DEPARTMENTS,
                employee,
                Map.of("parentId", 2, "name", "员工建项目", "type", "PROJECT"))
            .getStatusCode()
            .value());
    jdbc.update("DELETE FROM user_roles WHERE user_id=2");
    jdbc.update("INSERT INTO user_roles VALUES(2,1)");
    fixtureData().userRoles(2);
    assertEquals(
        403,
        call(HttpMethod.PATCH, DEPARTMENTS + "/2", token(2), Map.of("name", "非根管理员本人部门"))
            .getStatusCode()
            .value());
    String administrator = token(1);
    int missingContext =
        assertThrows(
                BusinessException.class,
                () -> departmentService.checkTarget("Bearer " + administrator, 2L, true))
            .getStatus();
    assertTrue(List.of(401, 403).contains(missingContext));
  }

  /** 部门写接口需真实落库并体现层级类型、统计与根保护。 */
  @Test
  @DisplayName("TC-R14 部门新增改名删除与范围总览")
  void R14_DepartmentLifecycle() {
    String token = token(1);
    ResponseEntity<JsonNode> created =
        call(
            HttpMethod.POST,
            DEPARTMENTS,
            token,
            Map.of("parentId", 2, "name", " 新项目 ", "type", "PROJECT"));
    assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
    long id = created.getBody().path("data").path("id").asLong();
    assertTrue(id > 0);
    assertEquals("新项目", created.getBody().path("data").path("name").asText());
    assertEquals("PROJECT", created.getBody().path("data").path("type").asText());
    assertEquals(
        200,
        call(HttpMethod.PATCH, DEPARTMENTS + "/" + id, token, Map.of("name", "改名项目"))
            .getStatusCode()
            .value());
    assertEquals(
        200, call(HttpMethod.DELETE, DEPARTMENTS + "/" + id, token, null).getStatusCode().value());
    assertEquals(
        409, call(HttpMethod.DELETE, DEPARTMENTS + "/1", token, null).getStatusCode().value());
    JsonNode overview = call(HttpMethod.GET, OVERVIEW, token, null).getBody().path("data");
    assertEquals(4, overview.path("totalUsers").asInt());
    assertEquals(3, overview.path("totalDepartments").asInt());
  }

  /** 改名后回传真实人数与删除资格，调用方不必重新读整棵目录才能得到正确状态。 */
  @Test
  @DisplayName("TC-R14 非空部门改名返回真实人数且不可删除")
  void R14_RenamedDepartmentReportsCurrentUsage() {
    String admin = token(1);
    ResponseEntity<JsonNode> renamed =
        call(HttpMethod.PATCH, DEPARTMENTS + "/2", admin, Map.of("name", "新部门名称"));
    assertEquals(200, renamed.getStatusCode().value());
    JsonNode node = renamed.getBody().path("data");
    assertEquals(3, node.path("directUsers").asInt());
    assertEquals(3, node.path("totalUsers").asInt());
    assertTrue(node.path("canDelete").isBoolean());
    assertFalse(node.path("canDelete").asBoolean());
  }

  /** 严格下级、合法类型、空节点和同级名称规则由服务端校验，未知ID及匿名也覆盖。 */
  @Test
  @DisplayName("TC-R14 部门维护错误码及局部范围独立于页面按钮")
  void R14_DepartmentBoundaries() {
    String admin = token(1), manager = token(2);
    assertEquals(401, call(HttpMethod.POST, DEPARTMENTS, "", Map.of()).getStatusCode().value());
    assertEquals(
        403,
        call(HttpMethod.PATCH, DEPARTMENTS + "/2", manager, Map.of("name", "本人部门"))
            .getStatusCode()
            .value());
    assertEquals(
        403,
        call(HttpMethod.PATCH, DEPARTMENTS + "/1", manager, Map.of("name", "上级部门"))
            .getStatusCode()
            .value());
    assertEquals(
        404,
        call(HttpMethod.PATCH, DEPARTMENTS + "/99999", admin, Map.of("name", "未知"))
            .getStatusCode()
            .value());
    assertEquals(
        "DEPARTMENT_NOT_EMPTY",
        call(HttpMethod.DELETE, DEPARTMENTS + "/2", admin, null).getBody().path("code").asText());
    assertEquals(
        "DEPARTMENT_TYPE_INVALID",
        call(
                HttpMethod.POST,
                DEPARTMENTS,
                manager,
                Map.of("parentId", 2, "name", "非法分公司", "type", "COMPANY"))
            .getBody()
            .path("code")
            .asText());
    assertEquals(
        "DEPARTMENT_TYPE_INVALID",
        call(
                HttpMethod.POST,
                DEPARTMENTS,
                admin,
                Map.of("parentId", 3, "name", "项目下级", "type", "PROJECT"))
            .getBody()
            .path("code")
            .asText());
    assertEquals(
        "DEPARTMENT_NAME_CONFLICT",
        call(
                HttpMethod.POST,
                DEPARTMENTS,
                manager,
                Map.of("parentId", 2, "name", " 项目 ", "type", "PROJECT"))
            .getBody()
            .path("code")
            .asText());
    assertEquals(
        400,
        call(
                HttpMethod.POST,
                DEPARTMENTS,
                manager,
                Map.of("parentId", 2, "name", " ", "type", "PROJECT"))
            .getStatusCode()
            .value());
    assertEquals(
        400,
        call(HttpMethod.PATCH, DEPARTMENTS + "/3", manager, Map.of("name", "项目", "parentId", 1))
            .getStatusCode()
            .value());
    assertEquals(
        200,
        call(HttpMethod.PATCH, DEPARTMENTS + "/3", manager, Map.of("name", "项目改名"))
            .getStatusCode()
            .value());
    assertEquals(
        200, call(HttpMethod.DELETE, DEPARTMENTS + "/3", manager, null).getStatusCode().value());
    assertEquals(
        404,
        call(HttpMethod.PATCH, DEPARTMENTS + "/3", admin, Map.of("name", "墓碑"))
            .getStatusCode()
            .value());
  }

  /** 在同一父节点执行合法上下界和上界外输入，检查失败没有部分写入。 */
  @Test
  @DisplayName("TC-R14 部门名称允许一至一百字符，超限时新增与改名均不写入")
  void R14_DepartmentNameLength() {
    String admin = token(1);
    for (int length : List.of(1, 100, 101)) {
      String name = "界".repeat(length);
      ResponseEntity<JsonNode> response = call(HttpMethod.POST, DEPARTMENTS, admin,
          Map.of("parentId", 2, "name", name, "type", "PROJECT"));
      assertEquals(length <= 100 ? 200 : 400, response.getStatusCode().value());
      assertEquals(length <= 100 ? 1 : 0, jdbc.queryForObject(
          "SELECT COUNT(*) FROM departments WHERE parent_id=2 AND name=?", Integer.class, name));
      if (length > 100) {
        assertEquals("INVALID_ARGUMENT", response.getBody().path("code").asText());
      }
    }
    String previous = jdbc.queryForObject("SELECT name FROM departments WHERE id=2", String.class);
    ResponseEntity<JsonNode> denied = call(HttpMethod.PATCH, DEPARTMENTS + "/2", admin,
        Map.of("name", "改".repeat(101)));
    assertEquals(400, denied.getStatusCode().value());
    assertEquals(previous,
        jdbc.queryForObject("SELECT name FROM departments WHERE id=2", String.class));
  }
}
