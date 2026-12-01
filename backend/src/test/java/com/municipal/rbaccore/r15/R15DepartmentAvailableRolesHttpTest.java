package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 从正式 HTTP 入口检验部门可用角色。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R15DepartmentAvailableRolesHttpTest extends OrganizationManagementHttpFixture {
  private static final String ROLES = "/api/roles";

  /** 可配置给部门的角色由角色页创建，无需预先绑定组织节点。 */
  @Test
  @DisplayName("TC-R15 部门可用角色可先独立于部门定义")
  void R15_createsReusableRoleWithoutOwner() {
    String admin = token(1);
    long role = createRole(admin, "shared-auditor", null);
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM roles WHERE code='shared-auditor' AND owner_department_id IS NULL",
            Integer.class));
    assertTrue(catalog(admin, 2, false).contains(role));
    assertFalse(catalog(admin, 2, true).contains(role));
    assertFalse(candidateIds(admin, 4).contains(role));
    assertEquals(403, grant(admin, 4, List.of(3L, role)).getStatusCode().value());
  }

  /** 同一角色可配置给两个节点，子部门不自动继承新的节点配置。 */
  @Test
  @DisplayName("TC-R15 多部门可配置同一角色，未配置的子部门不可新授")
  void R15_reusesOneRoleAcrossDepartments() {
    String admin = token(1);
    long role = createRole(admin, "shared-auditor", null);
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id) VALUES(8,'another','另一部门',1),"
            + "(9,'another-project','另一项目',8)");
    jdbc.update("DELETE FROM user_roles WHERE user_id IN (2,3,4)");
    jdbc.update("UPDATE users SET department_id=8 WHERE id=2");
    jdbc.update("UPDATE users SET department_id=9 WHERE id=3");
    assertEquals(204, changeAvailability(admin, 2, role, true).getStatusCode().value());
    assertEquals(204, changeAvailability(admin, 8, role, true).getStatusCode().value());
    assertEquals(List.of(role), catalog(admin, 8, true));
    for (int employee : List.of(2, 4)) {
      assertTrue(candidateIds(admin, employee).contains(role));
      assertEquals(200, grant(admin, employee, List.of(role)).getStatusCode().value());
    }
    assertFalse(candidateIds(admin, 3).contains(role));
    assertEquals(403, grant(admin, 3, List.of(role)).getStatusCode().value());
    assertEquals(
        List.of(2L, 4L),
        jdbc.queryForList(
            "SELECT user_id FROM user_roles WHERE role_id=? ORDER BY user_id", Long.class, role));
  }

  /** 有持有者时要先撤回其分配；撤回后允许清理节点配置。 */
  @Test
  @DisplayName("TC-R15 移除可用关系前须撤回当前部门既有分配")
  void R15_requiresExplicitRevocationBeforeRemovingPolicy() {
    String admin = token(1);
    long role = createRole(admin, "legacy-auditor", 2);
    jdbc.update("DELETE FROM user_roles WHERE user_id=4");
    assertEquals(200, grant(admin, 4, List.of(role)).getStatusCode().value());
    ResponseEntity<JsonNode> conflict = changeAvailability(admin, 2, role, false);
    assertEquals(409, conflict.getStatusCode().value(), String.valueOf(conflict.getBody()));
    assertEquals("ROLE_AVAILABILITY_IN_USE", conflict.getBody().path("code").asText());
    assertEquals(200, grant(admin, 4, List.of()).getStatusCode().value());
    assertEquals(204, changeAvailability(admin, 2, role, false).getStatusCode().value());
    assertFalse(candidateIds(admin, 4).contains(role));
    assertEquals(403, grant(admin, 4, List.of(role)).getStatusCode().value());
  }

  /** 调到已允许节点保留分配，再调到空配置节点时撤回，回迁不会恢复。 */
  @Test
  @DisplayName("TC-R09 调动使用目的部门政策，重新允许也不自动授予")
  void R09_transferAppliesDestinationPolicy() {
    String admin = token(1);
    long role = createRole(admin, "transfer-auditor", null);
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id) VALUES(8,'another','另一部门',1)");
    jdbc.update("DELETE FROM user_roles WHERE user_id=4");
    assertEquals(204, changeAvailability(admin, 2, role, true).getStatusCode().value());
    assertEquals(204, changeAvailability(admin, 8, role, true).getStatusCode().value());
    assertEquals(200, grant(admin, 4, List.of(role)).getStatusCode().value());
    move(admin, 8);
    assertEquals(List.of(role), assignedToEmployee());
    move(admin, 3);
    assertTrue(assignedToEmployee().isEmpty());
    move(admin, 2);
    assertTrue(assignedToEmployee().isEmpty());
  }

  /** 清理空部门配置只删除关系，保留其他节点及共享定义。 */
  @Test
  @DisplayName("TC-R10 空部门删除清理配置并保留共享角色")
  void R10_deletingEmptyDepartmentLeavesSharedDefinition() {
    String admin = token(1);
    long role = createRole(admin, "empty-auditor", null);
    assertEquals(204, changeAvailability(admin, 2, role, true).getStatusCode().value());
    assertEquals(204, changeAvailability(admin, 3, role, true).getStatusCode().value());
    assertEquals(
        200,
        call(HttpMethod.DELETE, DEPARTMENTS + "/3", admin, null).getStatusCode().value());
    assertEquals(
        List.of(2L),
        jdbc.queryForList(
            "SELECT department_id FROM role_department_rules WHERE role_id=?", Long.class, role));
    assertEquals(List.of(role), catalog(admin, 2, true));
    assertEquals(
        404,
        call(HttpMethod.GET, ROLES + "?availableToDepartmentId=3", admin, null)
            .getStatusCode().value());
  }

  /** 部门改名权限不能提升为角色政策权限，数据库也拒绝重复关系及孤立外键。 */
  @Test
  @DisplayName("TC-R15 角色配置限定有效管理员且数据库保持关系唯一和完整")
  void R15_protectsPolicyWritesAndDatabaseRelationships() {
    String admin = token(1);
    long role = createRole(admin, "protected-auditor", null);
    assertEquals(403, changeAvailability(token(2), 3, role, true).getStatusCode().value());
    assertEquals(400, changeAvailability(admin, 3, 1, true).getStatusCode().value());
    assertEquals(404, changeAvailability(admin, 3, 999999999, true).getStatusCode().value());
    assertEquals(204, changeAvailability(admin, 3, role, true).getStatusCode().value());
    assertEquals(204, changeAvailability(admin, 3, role, true).getStatusCode().value());
    assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
        "INSERT INTO role_department_rules VALUES(?,3,1)", role));
    assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
        "INSERT INTO role_department_rules VALUES(?,99999999,1)", role));
    assertEquals(List.of(role), catalog(admin, 3, true));
  }

  /** 正式角色创建入口允许旧来源可选，返回创建后的共享标识。 */
  private long createRole(String admin, String code, Integer owner) {
    Map<String, Object> body = new java.util.HashMap<>(
        Map.of("code", code, "name", "共享审计员", "type", "DEPARTMENT_CUSTOM"));
    if (owner != null) body.put("ownerDepartmentId", owner);
    ResponseEntity<JsonNode> response = call(HttpMethod.POST, ROLES, admin, body);
    assertEquals(201, response.getStatusCode().value(), String.valueOf(response.getBody()));
    return response.getBody().path("data").path("id").asLong();
  }

  /** 按当前节点和允许状态读取配置列表。 */
  private List<Long> catalog(String admin, int department, boolean allowed) {
    ResponseEntity<JsonNode> response = call(
        HttpMethod.GET,
        ROLES + "?availableToDepartmentId=" + department + "&policyAllowed=" + allowed,
        admin,
        null);
    return roleIds(response);
  }

  /** 调动员工走正式人员写入口。 */
  private void move(String admin, int department) {
    assertEquals(
        200,
        call(HttpMethod.PUT, USERS + "/4/department", admin, Map.of("departmentId", department))
            .getStatusCode().value());
  }

  /** 查询最终持有关系，避免只比较HTTP视图。 */
  private List<Long> assignedToEmployee() {
    return jdbc.queryForList("SELECT role_id FROM user_roles WHERE user_id=4", Long.class);
  }

  /** 按公开分页查询观察目标员工的可授角色。 */
  private List<Long> candidateIds(String admin, int employee) {
    ResponseEntity<JsonNode> response =
        call(HttpMethod.GET, USERS + "/" + employee + "/assignable-roles", admin, null);
    return roleIds(response);
  }

  /** 解析两处共享分页响应中的角色标识。 */
  private List<Long> roleIds(ResponseEntity<JsonNode> response) {
    assertEquals(200, response.getStatusCode().value(), String.valueOf(response.getBody()));
    return response.getBody().path("data").path("items").findValues("id").stream()
        .map(JsonNode::asLong)
        .toList();
  }

  /** 通过现有部门写入口维护独立角色关系。 */
  private ResponseEntity<JsonNode> changeAvailability(
      String admin, int department, long role, boolean allowed) {
    return call(
        HttpMethod.PATCH,
        DEPARTMENTS + "/" + department,
        admin,
        Map.of("roleId", role, "roleAllowed", allowed));
  }

  /** 保留正式人员角色整组替换入口。 */
  private ResponseEntity<JsonNode> grant(String admin, int employee, List<Long> ids) {
    return call(HttpMethod.PUT, USERS + "/" + employee + "/roles", admin, Map.of("ids", ids));
  }

}
