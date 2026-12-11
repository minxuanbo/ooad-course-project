package com.municipal.rbaccore.r24;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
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

/** 验证外部身份、部门与直属人员查询的门禁和分页契约。 */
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
class R24ExternalIdentityContractTest extends ExternalIdentityContractFixture {
  private static final String ROOT_CHILDREN = DIRECTORY + "?parentId=1";

  /** 身份最小投影有独立UL门禁，不允许普通教师枚举全体员工。 */
  @Test
  @DisplayName("TC-R24 身份查询先鉴权，允许后校验不存在主键与最小字段")
  void R24_UserLookupIsPermissionControlled() {
    String token = courseLogin();
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id=108");
    fixtureData().rolePermissions(2);
    request(USER_LOOKUP, HttpMethod.GET, token, null, 403);
    jdbc.update("INSERT INTO role_permissions VALUES(2,107)");
    fixtureData().rolePermissions(2);
    JsonNode user = request(USER_LOOKUP, HttpMethod.GET, token, null, 200);
    assertEquals(
        JsonNodeFactory.instance.objectNode()
            .put("userId", "3")
            .put("no", "r29-unassigned")
            .put("name", "虚构员工3"),
        user);
    request(MISSING_USER_LOOKUP, HttpMethod.GET, token, null, 404);
    request(INVALID_USER_LOOKUP, HttpMethod.GET, token, null, 400);
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_path=? AND"
                + " event_type='AUTHORIZATION' AND allowed=1 AND http_status=200",
            Integer.class,
            USER_LOOKUP));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_path=? AND"
                + " event_type='AUTHORIZATION' AND allowed=0 AND http_status=403",
            Integer.class,
            USER_LOOKUP));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_path=? AND"
                + " event_type='AUTHORIZATION' AND allowed=1 AND http_status=404",
            Integer.class,
            MISSING_USER_LOOKUP));
  }

  /** HTTP入口限制JavaScript安全整数，不能让超界Long进入查人用例。 */
  @Test
  @DisplayName("TC-R24 身份用户ID拒绝安全整数上限之外的值")
  void R24_UserIdentityRejectsUnsafeInteger() {
    String token = courseLogin();
    jdbc.update("INSERT INTO role_permissions VALUES(2,107)");
    fixtureData().rolePermissions(2);
    request(UNSAFE_USER_LOOKUP, HttpMethod.GET, token, null, 400);
  }

  /** 已获目录权限的人员可从可信根逐层查看全组织，墓碑仍不可见。 */
  @Test
  @DisplayName("TC-R24 外部部门从可信根查询全组织，保留逐层分页、搜索和子节点标记")
  void R24_DepartmentDirectoryTraversesOrganizationFromTrustedRoot() {
    prepareDirectory();
    String token = courseLogin();
    JsonNode roots = request(DIRECTORY, HttpMethod.GET, token, null, 200);
    assertEquals(1, roots.path("page").asInt());
    assertEquals(20, roots.path("pageSize").asInt());
    assertEquals(1, roots.path("total").asInt());
    assertEquals(1, roots.path("items").get(0).path("id").asInt());
    assertTrue(roots.path("items").get(0).path("hasChildren").asBoolean());
    JsonNode filtered =
        request(DIRECTORY + "?parentId=1&keyword=r32-b", HttpMethod.GET, token, null, 200);
    assertEquals(
        JsonNodeFactory.instance.objectNode()
            .put("id", 3)
            .put("code", "r32-b")
            .put("name", "分公司")
            .put("parentId", 1)
            .put("hasChildren", false),
        filtered.path("items").get(0));
    jdbc.update("UPDATE users SET department_id=2 WHERE id=2");
    fixtureData().person(2);
    JsonNode trustedRoot =
        request(DIRECTORY, HttpMethod.GET, token, null, 200).path("items").get(0);
    assertEquals(
        JsonNodeFactory.instance.objectNode()
            .put("id", 1)
            .put("code", "r29-root")
            .put("name", "联调总公司")
            .putNull("parentId")
            .put("hasChildren", true),
        trustedRoot);
    for (long unavailable : List.of(5L, 999999L)) {
      assertEquals(
          "IDENTITY_DEPARTMENT_NOT_FOUND",
          request(DIRECTORY + "?parentId=" + unavailable, HttpMethod.GET, token, null, 404)
              .path("code")
              .asText());
    }
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=110");
    request(DIRECTORY + "?parentId=999999", HttpMethod.GET, token, null, 403);
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_path=? AND"
                + " event_type='AUTHORIZATION' AND http_status=403 AND allowed=0",
            Integer.class,
            DIRECTORY));
    jdbc.update("UPDATE api_resources SET enabled=1 WHERE id=110");
    jdbc.update("UPDATE import_sources SET department_id=2 WHERE source_key='总公司'");
    JsonNode denial = request(DIRECTORY, HttpMethod.GET, token, null, 403);
    assertEquals("MANAGEMENT_SCOPE_DENIED", denial.path("code").asText());
    String requestId = denial.path("requestId").asText();
    assertFalse(requestId.isBlank());
    List<Map<String, Object>> events =
        jdbc.queryForList(
            "SELECT request_path,event_type,http_status,allowed,reason"
                + " FROM authorization_logs WHERE request_id=?",
            requestId);
    assertEquals(1, events.size());
    assertEquals(
        Map.of(
            "request_path", DIRECTORY,
            "event_type", "AUTHORIZATION",
            "http_status", 403,
            "allowed", false,
            "reason", "MANAGEMENT_SCOPE_DENIED"),
        events.getFirst());
    request(DIRECTORY + "?parentId=3", HttpMethod.GET, token, null, 200);
    jdbc.update("DELETE FROM import_sources WHERE source_key='总公司'");
    assertEquals(
        "MANAGEMENT_SCOPE_DENIED",
        request(DIRECTORY, HttpMethod.GET, token, null, 403).path("code").asText());
  }

  /** 逐层查看时，页首、末页和超末页对同一父节点报告同一个总数。 */
  @Test
  @DisplayName("TC-R24-C 部门目录的默认、最小、最大、末页、超末页及空集")
  void R24_DepartmentDirectoryPaginationClasses() {
    prepareDirectory();
    String token = courseLogin();
    assertPage(ROOT_CHILDREN, token, 1, 20, 2, "id", List.of("2", "3"));
    assertPage(ROOT_CHILDREN + "&page=1&pageSize=1", token, 1, 1, 2, "id", List.of("2"));
    assertPage(ROOT_CHILDREN + "&page=2&pageSize=1", token, 2, 1, 2, "id", List.of("3"));
    assertPage(ROOT_CHILDREN + "&page=3&pageSize=1", token, 3, 1, 2, "id", List.of());
    assertPage(ROOT_CHILDREN + "&pageSize=100", token, 1, 100, 2, "id", List.of("2", "3"));
    assertPage(
        ROOT_CHILDREN + "&page=2147483647&pageSize=100",
        token,
        Integer.MAX_VALUE,
        100,
        2,
        "id",
        List.of());
    assertPage(
        ROOT_CHILDREN + "&keyword=" + "a".repeat(100), token, 1, 20, 0, "id", List.of());
    assertPage(DIRECTORY + "?parentId=2", token, 1, 20, 1, "id", List.of("4"));
    assertPage(DIRECTORY + "?parentId=3", token, 1, 20, 0, "id", List.of());
  }

  /** 每个有效部门可查直属人员，查询权限即时重新校验。 */
  @Test
  @DisplayName("TC-R24 部门用户精确直属分页、最小字段、缺失部门及即时撤权")
  void R24_DepartmentUsersAreMinimalAndPermissionControlled() {
    prepareDirectory();
    String token = courseLogin();
    JsonNode result = request(DEPARTMENT_USERS + "?pageSize=2", HttpMethod.GET, token, null, 200);
    assertEquals(3, result.path("total").asInt());
    assertEquals(2, result.path("items").size());
    JsonNode user = result.path("items").get(0);
    assertEquals(
        JsonNodeFactory.instance.objectNode()
            .put("userId", "1")
            .put("no", "r29-admin")
            .put("name", "虚构员工1")
            .put("departmentId", 1)
            .put("departmentName", "联调总公司"),
        user);
    assertEquals(
        1,
        request(DEPARTMENT_USERS + "?keyword=r29-employee", HttpMethod.GET, token, null, 200)
            .path("total")
            .asInt());
    for (long unavailable : List.of(5L, 999999L)) {
      assertEquals(
          "IDENTITY_DEPARTMENT_NOT_FOUND",
          request(DIRECTORY + "/" + unavailable + "/users", HttpMethod.GET, token, null, 404)
              .path("code")
              .asText());
    }
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=111");
    request(DEPARTMENT_USERS, HttpMethod.GET, token, null, 403);
    request(DIRECTORY + "/999999/users", HttpMethod.GET, token, null, 403);
    jdbc.update("UPDATE api_resources SET enabled=1 WHERE id=111");
    jdbc.update("UPDATE users SET department_id=2 WHERE id=2");
    fixtureData().person(2);
    jdbc.update("UPDATE users SET department_id=3 WHERE id=3");
    fixtureData().person(3);
    assertEquals(
        1, request(DEPARTMENT_USERS, HttpMethod.GET, token, null, 200).path("total").asInt());
    JsonNode otherBranch = request(DIRECTORY + "/3/users", HttpMethod.GET, token, null, 200);
    assertEquals(1, otherBranch.path("total").asInt());
    assertEquals(
        JsonNodeFactory.instance.objectNode()
            .put("userId", "3")
            .put("no", "r29-unassigned")
            .put("name", "虚构员工3")
            .put("departmentId", 3)
            .put("departmentName", "分公司"),
        otherBranch.path("items").get(0));
    assertEquals(
        0,
        request(DIRECTORY + "/3/users?keyword=no-match", HttpMethod.GET, token, null, 200)
            .path("total")
            .asInt());
  }

  /** 末页不足一整页，且当前部门人数与筛选后的零项都有明确响应。 */
  @Test
  @DisplayName("TC-R24-C 直属人员目录的默认、最小、最大、末页、超末页及空集")
  void R24_DepartmentUsersPaginationClasses() {
    prepareDirectory();
    String token = courseLogin();
    List<String> rootEmployees = List.of("r29-admin", "r29-employee", "r29-unassigned");
    assertPage(DEPARTMENT_USERS, token, 1, 20, 3, "no", rootEmployees);
    assertPage(
        DEPARTMENT_USERS + "?page=1&pageSize=1", token, 1, 1, 3, "no", List.of("r29-admin"));
    assertPage(
        DEPARTMENT_USERS + "?page=2&pageSize=2",
        token,
        2,
        2,
        3,
        "no",
        List.of("r29-unassigned"));
    assertPage(DEPARTMENT_USERS + "?page=3&pageSize=2", token, 3, 2, 3, "no", List.of());
    assertPage(DEPARTMENT_USERS + "?pageSize=100", token, 1, 100, 3, "no", rootEmployees);
    assertPage(
        DEPARTMENT_USERS + "?page=2147483647&pageSize=100",
        token,
        Integer.MAX_VALUE,
        100,
        3,
        "no",
        List.of());
    assertPage(
        DEPARTMENT_USERS + "?keyword=" + "a".repeat(100), token, 1, 20, 0, "no", List.of());
    assertPage(DIRECTORY + "/2/users", token, 1, 20, 1, "no", List.of("r32-child"));
    assertPage(DIRECTORY + "/3/users", token, 1, 20, 0, "no", List.of());
  }

  /** 同一组非法输入分别请求两个真实 Controller 路由。 */
  @Test
  @DisplayName("TC-R24-D 两个目录入口分别拒绝非法页码、大小、整数溢出和关键词长度")
  void R24_RejectsInvalidPaginationOnEachDirectory() {
    prepareDirectory();
    String token = courseLogin();
    List<String> invalidQueries =
        List.of(
            "page=0",
            "page=-1",
            "page=1.5",
            "page=abc",
            "page=2147483648",
            "pageSize=0",
            "pageSize=-1",
            "pageSize=1.5",
            "pageSize=abc",
            "pageSize=101",
            "pageSize=2147483648",
            "keyword=" + "a".repeat(101));
    for (String path : List.of(DIRECTORY, DEPARTMENT_USERS)) {
      for (String query : invalidQueries) {
        JsonNode result = request(path + "?" + query, HttpMethod.GET, token, null, 400);
        assertEquals("INVALID_ARGUMENT", result.path("code").asText(), path + "?" + query);
      }
    }
  }

  /** 外部目录和按 ID 查人独立读取同次请求的实际 API 映射。 */
  @Test
  @DisplayName("TC-R24-E 单一目录授权不放行其他目录或独立查人")
  void R24_DirectoryAndUserLookupGrantsAreIndependent() {
    prepareDirectory();
    String token = courseLogin();
    Map<String, Integer> grantByPath = Map.of(DIRECTORY, 110, DEPARTMENT_USERS, 111, USER_LOOKUP, 107);
    for (Map.Entry<String, Integer> grant : grantByPath.entrySet()) {
      jdbc.update(
          "DELETE FROM role_permissions WHERE role_id=2 AND permission_id IN (107,108,110,111)");
      jdbc.update("INSERT INTO role_permissions VALUES(2,?)", grant.getValue());
      fixtureData().rolePermissions(2);
      for (String path : grantByPath.keySet()) {
        if (path.equals(grant.getKey())) {
          request(path, HttpMethod.GET, token, null, 200);
        } else {
          JsonNode denial = request(path, HttpMethod.GET, token, null, 403);
          assertEquals("PERMISSION_DENIED", denial.path("code").asText());
        }
      }
    }
    for (String path : grantByPath.keySet()) {
      request(path, HttpMethod.GET, null, null, 401);
    }
  }

  /** 身份字符串格式合法但本系统没有对应对象时按协议返回不存在。 */
  @Test
  @DisplayName("TC-R24 字符串用户标识不存在时返回协议404而非内部解析异常")
  void R24_UnknownStringIdentityReturnsContractError() {
    String token = courseLogin();
    assertEquals(
        "IDENTITY_USER_NOT_FOUND",
        request("/auth/users/sso-missing", HttpMethod.GET, token, null, 404).path("code").asText());
    request(MISSING_USER_LOOKUP, HttpMethod.GET, token, null, 404);
  }

  /** 同时校验分页元数据、总数与稳定排序后的条目，区分空数组和字段缺失。 */
  private void assertPage(
      String path,
      String token,
      int page,
      int pageSize,
      int total,
      String itemKey,
      List<String> expectedItems) {
    JsonNode result = request(path, HttpMethod.GET, token, null, 200);
    assertEquals(page, result.path("page").asInt(-1), path);
    assertEquals(pageSize, result.path("pageSize").asInt(-1), path);
    assertEquals(total, result.path("total").asInt(-1), path);
    JsonNode items = result.path("items");
    assertTrue(items.isArray(), path);
    assertEquals(expectedItems.size(), items.size(), path);
    for (int index = 0; index < expectedItems.size(); index++) {
      assertEquals(expectedItems.get(index), items.get(index).path(itemKey).asText(), path);
    }
  }

  /** 补充目录授权、不同部门及跨部门人员。 */
  private void prepareDirectory() {
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id,type)"
            + " VALUES(2,'r32-a','本部部门',1,'DEPARTMENT'),(3,'r32-b','分公司',1,'COMPANY'),(4,'r32-project','部门项目',2,'PROJECT')");
    jdbc.update(
        "INSERT INTO departments(id,code,name,parent_id,type,deleted)"
            + " VALUES(5,'r32-deleted','墓碑部门',1,'DEPARTMENT',1)");
    for (int id = 110; id <= 111; id++) {
      jdbc.update(
          "INSERT INTO permissions(id,system_id,code,name,type,enabled) VALUES(?,2,?,?,'API',1)",
          id,
          "DIR" + id,
          "目录查询" + id);
      jdbc.update(
          "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
              + " VALUES(?,2,'GET',?,1)",
          id,
          id == 110 ? DIRECTORY : "/auth/departments/{departmentId}/users");
      jdbc.update("INSERT INTO permission_apis VALUES(?,?)", id, id);
      jdbc.update("INSERT INTO role_permissions VALUES(1,?),(2,?)", id, id);
      fixtureData().rolePermissions(1, 2);
    }
    fixtureData().user(4L, "r32-child", passwords.encode(PASSWORD), "子部门员工", null, null, 2, true);
  }
}
