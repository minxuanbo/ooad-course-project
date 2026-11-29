package com.municipal.rbaccore.r24;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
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
  /** 身份最小投影有独立UL门禁，不允许普通教师枚举全体员工。 */
  @Test
  @DisplayName("TC-R24 身份查询先鉴权，允许后校验不存在主键与最小字段")
  void R24_UserLookupIsPermissionControlled() {
    String token = courseLogin();
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id=108");
    request(USER_LOOKUP, HttpMethod.GET, token, null, 403);
    jdbc.update("INSERT INTO role_permissions VALUES(2,107)");
    JsonNode user = request(USER_LOOKUP, HttpMethod.GET, token, null, 200);
    assertEquals("r29-unassigned", user.path("no").asText());
    assertEquals("虚构员工3", user.path("name").asText());
    assertEquals(3, user.size());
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
    request(UNSAFE_USER_LOOKUP, HttpMethod.GET, token, null, 400);
  }

  /** 部门列表只逐层返回，分页从1开始，墓碑与外部父引用不泄漏。 */
  @Test
  @DisplayName("TC-R24 外部部门逐层分页、编码搜索、hasChildren及范围根")
  void R24_DepartmentDirectoryIsLayeredAndScoped() {
    prepareDirectory();
    String token = courseLogin();
    JsonNode roots = request(DIRECTORY, HttpMethod.GET, token, null, 200);
    assertEquals(1, roots.path("page").asInt());
    assertEquals(20, roots.path("pageSize").asInt());
    assertEquals(1, roots.path("total").asInt());
    assertEquals(1, roots.path("items").get(0).path("id").asInt());
    assertTrue(roots.path("items").get(0).path("hasChildren").asBoolean());
    JsonNode children =
        request(DIRECTORY + "?parentId=1&pageSize=1", HttpMethod.GET, token, null, 200);
    assertEquals(2, children.path("total").asInt());
    assertEquals(1, children.path("items").size());
    JsonNode filtered =
        request(DIRECTORY + "?parentId=1&keyword=r32-b", HttpMethod.GET, token, null, 200);
    assertEquals(3, filtered.path("items").get(0).path("id").asInt());
    jdbc.update("UPDATE users SET department_id=2 WHERE id=2");
    JsonNode local = request(DIRECTORY, HttpMethod.GET, token, null, 200).path("items").get(0);
    assertEquals(2, local.path("id").asInt());
    assertTrue(local.path("parentId").isNull());
    request(DIRECTORY + "?parentId=1", HttpMethod.GET, token, null, 403);
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM authorization_logs WHERE request_path=? AND"
                + " event_type='AUTHORIZATION' AND http_status=403 AND allowed=0",
            Integer.class,
            DIRECTORY));
    request(DIRECTORY + "?page=0", HttpMethod.GET, token, null, 400);
    request(DIRECTORY + "?pageSize=101", HttpMethod.GET, token, null, 400);
    assertEquals(
        0,
        request(DIRECTORY + "?page=2147483647&pageSize=100", HttpMethod.GET, token, null, 200)
            .path("items")
            .size());
  }

  /** 部门用户查询不递归、不返回联系方式，越界与失权均拒绝。 */
  @Test
  @DisplayName("TC-R24 部门用户精确直属分页、最小字段、缺失部门及即时撤权")
  void R24_DepartmentUsersAreMinimalAndPermissionControlled() {
    prepareDirectory();
    String token = courseLogin();
    JsonNode result = request(DEPARTMENT_USERS + "?pageSize=2", HttpMethod.GET, token, null, 200);
    assertEquals(3, result.path("total").asInt());
    assertEquals(2, result.path("items").size());
    JsonNode user = result.path("items").get(0);
    assertEquals(5, user.size());
    assertEquals("r29-admin", user.path("no").asText());
    assertFalse(user.has("phone"));
    assertEquals(
        1,
        request(DEPARTMENT_USERS + "?keyword=r29-employee", HttpMethod.GET, token, null, 200)
            .path("total")
            .asInt());
    request("/auth/departments/999999/users", HttpMethod.GET, token, null, 404);
    jdbc.update("UPDATE api_resources SET enabled=0 WHERE id=111");
    request(DEPARTMENT_USERS, HttpMethod.GET, token, null, 403);
    jdbc.update("UPDATE api_resources SET enabled=1 WHERE id=111");
    jdbc.update("UPDATE users SET department_id=2 WHERE id=2");
    request(DEPARTMENT_USERS, HttpMethod.GET, token, null, 403);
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
    }
    jdbc.update(
        "INSERT INTO users(id,username,password_hash,name,department_id,enabled)"
            + " VALUES(4,'r32-child',?,'子部门员工',2,1)",
        passwords.encode(PASSWORD));
  }
}
