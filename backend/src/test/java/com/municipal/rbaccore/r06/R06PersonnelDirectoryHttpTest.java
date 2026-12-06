package com.municipal.rbaccore.r06;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ManagementHttpFixture;
import java.util.*;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 核对组织和人员目录的查询范围及筛选。 */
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
class R06PersonnelDirectoryHttpTest extends ManagementHttpFixture {
  /** 选择部门限制筛选结果，各分支的可见性由同一读取权限决定。 */
  @Test
  @DisplayName("TC-R06 部门直属与角色成员组合查询保持范围、状态和分页一致")
  void R06_DepartmentAndRoleMembers() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    long role = jdbc.queryForObject("SELECT id FROM roles WHERE management_level=3", Long.class);
    long direct =
        jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE department_id=?", Long.class, rootId);
    JsonNode root =
        body(request(
                "GET",
                USERS + "?departmentId=" + rootId + "&departmentScope=DIRECT&size=100",
                admin,
                null))
            .path("data");
    assertEquals(direct, root.path("total").asLong());
    for (JsonNode user : root.path("items"))
      assertEquals(rootId, user.path("departmentId").asLong());
    long all =
        jdbc.queryForObject("SELECT COUNT(*) FROM user_roles WHERE role_id=?", Long.class, role);
    JsonNode members =
        body(request("GET", USERS + "?roleId=" + role + "&size=1", admin, null)).path("data");
    assertEquals(all, members.path("total").asLong());
    assertEquals(1, members.path("items").size());
    assertTrue(
        members
            .path("items")
            .get(0)
            .path("roles")
            .findValuesAsText("id")
            .contains(Long.toString(role)));
    long own =
        jdbc.queryForObject(
            "SELECT department_id FROM users WHERE id=?", Long.class, departmentManagerId);
    long localCount =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM users u JOIN user_roles ur ON u.id=ur.user_id WHERE"
                + " u.department_id=? AND ur.role_id=?",
            Long.class,
            own,
            role);
    String local = token(departmentManager, PASSWORD);
    JsonNode localMembers =
        body(request(
                "GET",
                USERS + "?roleId=" + role + "&departmentId=" + own + "&departmentScope=DIRECT",
                local,
                null))
            .path("data");
    assertEquals(localCount, localMembers.path("total").asLong());
    assertTrue(localCount < all);
    ResponseEntity<String> outside =
        request("GET", USERS + "?departmentId=" + rootId + "&departmentScope=DIRECT", local, null);
    assertEquals(200, outside.getStatusCode().value());
    JsonNode outsideData = body(outside).path("data");
    assertEquals(direct, outsideData.path("total").asLong());
    assertEquals(root.path("items").findValues("id"), outsideData.path("items").findValues("id"));
    assertEquals(
        404,
        request("GET", USERS + "?departmentId=999999999&departmentScope=DIRECT", admin, null)
            .getStatusCode()
            .value());
    assertEquals(
        0,
        body(request("GET", USERS + "?roleId=999999999", admin, null))
            .path("data")
            .path("total")
            .asLong());
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=?", role);
    try {
      assertEquals(
          all,
          body(request("GET", USERS + "?roleId=" + role, admin, null))
              .path("data")
              .path("total")
              .asLong());
      assertEquals(
          0,
          body(request("GET", USERS + "?roleId=" + role + "&enabled=false", admin, null))
              .path("data")
              .path("total")
              .asLong());
    } finally {
      jdbc.update("UPDATE roles SET enabled=1 WHERE id=?", role);
    }
  }

  /** 新筛选在API边界拒绝非法ID和缺少目标部门的直属查询。 */
  @Test
  @DisplayName("TC-R06 成员筛选拒绝不合法枚举与非安全整数")
  void R06_MemberQueryValidation() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    for (String query :
        List.of(
            "roleId=0",
            "roleId=-1",
            "roleId=9007199254740992",
            "roleId=abc",
            "departmentScope=direct",
            "departmentScope=ALL",
            "departmentScope=DIRECT")) {
      assertEquals(
          400, request("GET", USERS + "?" + query, admin, null).getStatusCode().value(), query);
    }
  }

  /** 查询权限覆盖整棵组织，返回真实父链及全组织的分页总数。 */
  @Test
  @DisplayName("TC-R06 全组织读取支持筛选和分页边界")
  void R06_ReadsFullTreeAndPersonDirectory() throws Exception {
    String token = token(departmentManager, PASSWORD);
    long departmentId =
        jdbc.queryForObject(
            "SELECT department_id FROM users WHERE id=?", Long.class, departmentManagerId);
    long parentId =
        jdbc.queryForObject(
            "SELECT parent_id FROM departments WHERE id=?", Long.class, departmentId);
    long expected = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    long expectedSearch =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE LOWER(username) LIKE '%sg%' OR LOWER(name) LIKE '%sg%'",
            Long.class);
    JsonNode tree = body(request("GET", TREE, token, null)).get("data");
    assertEquals(110, tree.size());
    assertEquals(rootId, tree.get(0).get("id").asLong());
    assertTrue(tree.get(0).get("parentId").isNull());
    JsonNode own =
        StreamSupport.stream(tree.spliterator(), false)
            .filter(node -> departmentId == node.path("id").asLong())
            .findFirst()
            .orElseThrow();
    assertEquals(parentId, own.path("parentId").asLong());
    long adminId =
        jdbc.queryForObject(
            "SELECT user_id FROM import_sources WHERE source_type='BOOTSTRAP'", Long.class);
    long minOther =
        jdbc.queryForObject("SELECT MIN(id) FROM users WHERE id<>?", Long.class, adminId);
    JsonNode first = body(request("GET", USERS + "?size=1", token, null)).get("data");
    JsonNode second = body(request("GET", USERS + "?size=1&page=1", token, null)).get("data");
    assertEquals(expected, first.get("total").asLong());
    assertEquals(expected, second.get("total").asLong());
    // 初始化来源管理员固定首位，其余人员按id稳定升序，翻页不重复。
    assertEquals(adminId, first.get("items").get(0).get("id").asLong());
    assertEquals(minOther, second.get("items").get(0).get("id").asLong());
    assertTrue(minOther < adminId);
    assertFalse(first.get("items").get(0).has("phone"));
    assertEquals(
        expectedSearch,
        body(request("GET", USERS + "?q=sg", token, null)).get("data").get("total").asLong());
    JsonNode beyond =
        body(request("GET", USERS + "?page=100000&size=100", token, null)).get("data");
    assertEquals(0, beyond.get("items").size());
    assertEquals(expected, beyond.get("total").asLong());
    ResponseEntity<String> largestResponse =
        request("GET", USERS + "?page=2147483647&size=100", token, null);
    assertEquals(200, largestResponse.getStatusCode().value());
    JsonNode largest = body(largestResponse).get("data");
    assertEquals(0, largest.get("items").size());
    assertEquals(expected, largest.get("total").asLong());
    assertEquals(
        0,
        body(request("GET", USERS + "?q=not-a-person-t05", token, null))
            .get("data")
            .get("total")
            .asLong());
    assertEquals(
        200,
        request("GET", USERS + "?departmentId=" + rootId, token, null).getStatusCode().value());
    assertEquals(
        404,
        request("GET", USERS + "?departmentId=999999999", token, null).getStatusCode().value());
    String rootToken = token("admin", ADMIN_PASSWORD);
    assertEquals(
        404,
        request("GET", USERS + "?departmentId=999999999", rootToken, null).getStatusCode().value());
    assertEquals(
        10001, body(request("GET", USERS, rootToken, null)).get("data").get("total").asLong());
    assertEquals(403, request("GET", UNREGISTERED, rootToken, null).getStatusCode().value());
  }

  /** 初始化来源管理员置顶且兼容自定义工号，筛选排除时不插回，翻页不重复。 */
  @Test
  @DisplayName("TC-R06 初始化管理员按来源置顶且筛选排除不插回")
  void R06_InitialAdminOrdering() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    long adminId =
        jdbc.queryForObject(
            "SELECT user_id FROM import_sources WHERE source_type='BOOTSTRAP'", Long.class);
    try {
      // 管理员按导入来源识别，不按工号猜测：改名后仍固定首位。
      jdbc.update("UPDATE users SET username=? WHERE id=?", "ceo-custom-100001", adminId);
      JsonNode first = body(request("GET", USERS + "?size=1", admin, null)).get("data");
      assertEquals(adminId, first.get("items").get(0).get("id").asLong());
      assertEquals(
          "ceo-custom-100001", first.get("items").get(0).get("username").asText());
      java.util.Set<Long> seen = new java.util.LinkedHashSet<>();
      for (int page = 0; page < 5; page++) {
        JsonNode slice = body(request("GET", USERS + "?size=100&page=" + page, admin, null)).get("data");
        slice.get("items").forEach(item -> assertTrue(seen.add(item.get("id").asLong())));
      }
      assertTrue(seen.contains(adminId));
      // 选择不含管理员的部门直属筛选，管理员不得插回，其余按id升序。
      long otherDepartment =
          jdbc.queryForObject(
              "SELECT d.id FROM departments d WHERE d.id<>(SELECT department_id FROM users WHERE"
                  + " id=?) AND EXISTS(SELECT 1 FROM users u WHERE u.department_id=d.id)"
                  + " ORDER BY d.id LIMIT 1",
              Long.class,
              adminId);
      JsonNode filtered =
          body(request(
                  "GET",
                  USERS + "?departmentId=" + otherDepartment + "&departmentScope=DIRECT&size=100",
                  admin,
                  null))
              .get("data");
      long previous = 0;
      for (JsonNode item : filtered.get("items")) {
        long id = item.get("id").asLong();
        assertNotEquals(adminId, id);
        assertTrue(id > previous);
        previous = id;
      }
    } finally {
      jdbc.update("UPDATE users SET username=? WHERE id=?", "admin", adminId);
    }
  }

  /** 人员过滤和分页的非法值在查询执行前拒绝。 */
  @Test
  @DisplayName("TC-R06 人员组合筛选拒绝非法查询参数")
  void R06_RejectsInvalidPersonnelFilters() throws Exception {
    String admin = token("admin", ADMIN_PASSWORD);
    for (String query :
        List.of(
            "?enabled=yes",
            "?departmentId=0",
            "?q=" + "x".repeat(101))) {
      assertEquals(400, request("GET", USERS + query, admin, null).getStatusCode().value());
    }
  }
}
