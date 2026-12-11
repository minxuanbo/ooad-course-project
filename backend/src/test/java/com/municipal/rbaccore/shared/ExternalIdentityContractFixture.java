package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 在隔离MySQL测试库准备管理端与课程身份契约的真实HTTP夹具。 */
public abstract class ExternalIdentityContractFixture extends MongoAuditFixture {
  protected static final String LOGIN = "/auth/login";
  protected static final String ME = "/auth/me";
  protected static final String CHECK = "/auth/permissions/MTR";
  protected static final String RBAC_LOGIN = "/api/auth/login";
  protected static final String RBAC_ME = "/api/me";
  protected static final String SYSTEMS = "/api/systems";
  protected static final String ROLE_PERMISSIONS = "/api/roles/2/permissions";
  protected static final String PERMISSION_APIS = "/api/permissions/103/apis";
  protected static final String PERMISSION_STATE = "/api/permissions/101";
  protected static final String API_STATE = "/api/api-resources/100";
  protected static final String USER_ROLES = "/api/users/2/roles";
  protected static final String USER_LOOKUP = "/auth/users/3";
  protected static final String MISSING_USER_LOOKUP = "/auth/users/999999";
  protected static final String INVALID_USER_LOOKUP = "/auth/users/0";
  protected static final String UNSAFE_USER_LOOKUP = "/auth/users/9007199254740992";
  protected static final String UNKNOWN_PERMISSION = "/auth/permissions/CRS";
  protected static final String TARGET_CANDIDATES = "/api/users/3/assignable-roles";
  protected static final String TARGET_ROLES = "/api/users/3/roles";
  protected static final String IDENTITY_API_STATE = "/api/api-resources/105";
  protected static final String PASSWORD = "r29-fixture-password";
  protected static final String APP_LOGOUT = "/auth/logout";
  protected static final String DIRECTORY = "/auth/departments";
  protected static final String DEPARTMENT_USERS = "/auth/departments/1/users";
  protected static final String API_AUTHORITY = "/auth/api-permissions/createTerm";
  protected static final String PERMISSION_QUERY = "/auth/permissions/TC";
  protected static final String LOGS = "/api/authorization-logs";
  @Autowired
  protected PersonnelProtection fixtureProtection;

  /** 以当前测试上下文的技术配置准备合法的虚构数据变更。 */
  protected ProtectedFixtureData fixtureData() {
    return new ProtectedFixtureData(jdbc, fixtureProtection);
  }

  @Autowired
  protected TestRestTemplate http;
  @Autowired
  protected JdbcTemplate jdbc;
  @Autowired
  protected PasswordEncoder passwords;

  /** 每项只清理明确的本机专用测试库，重建最小可信根及完整维护者。 */
  @BeforeEach
  protected void prepareIsolatedFixture() throws Exception {
    assertEquals("rbac_core_t07_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
    ProtectedFixtureData data = new ProtectedFixtureData(jdbc, fixtureProtection);
    jdbc.update("UPDATE permissions SET parent_id=NULL");
    auditCollection().deleteMany(com.mongodb.client.model.Filters.empty());
    for (String table :
        List.of(
            "api_operations",
            "application_profiles",
            "bootstrap_receipts",
            "import_sources",
            "user_roles",
            "role_permissions",
            "role_inheritance",
            "permission_apis",
            "users",
            "roles",
            "permissions",
            "api_resources",
            "systems")) {
      jdbc.update("DELETE FROM " + table);
    }
    jdbc.update("UPDATE departments SET parent_id=NULL");
    jdbc.update("DELETE FROM departments");
    jdbc.update(
        "INSERT INTO departments(id,code,name,type) VALUES(1,'r29-root','联调总公司','HEADQUARTERS')");
    data.root(1);
    jdbc.update(
        "INSERT INTO systems(id,code,name,enabled)"
            + " VALUES(1,'rbac','RBAC',1),(2,'course-project-management','课程项目管理',1),(3,'unapproved','未接入系统',1)");
    data.role(1L, "r29-admin", "完整维护者", "SYSTEM_BUILTIN", 5, null, null);
    data.role(2L, "r29-course", "课程教师", "GLOBAL_CUSTOM", null, null, null);
    data.role(3L, "r29-ordinary", "普通员工", "SYSTEM_BUILTIN", 1, null, null);
    for (long id = 1; id <= 3; id++) {
      String username = id == 1 ? "r29-admin" : id == 2 ? "r29-employee" : "r29-unassigned";
      data.user(id, username, passwords.encode(PASSWORD), "虚构员工" + id, null, null, 1, true);
      jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", id, id);
    }
    data.userRoles(1, 2, 3);
    long next = 1;
    for (Map.Entry<String, List<RbacCatalog.Route>> entry : RbacCatalog.definitions().entrySet()) {
      long permission = next;
      jdbc.update(
          "INSERT INTO permissions(id,system_id,code,name,type,enabled) VALUES(?,1,?,?,'BUTTON',1)",
          permission,
          entry.getKey(),
          entry.getKey());
      jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(1,?)", permission);
      for (RbacCatalog.Route route : entry.getValue()) {
        jdbc.update(
            "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
                + " VALUES(?,1,?,?,1)",
            next,
            route.method(),
            route.path());
        jdbc.update(
            "INSERT INTO permission_apis(permission_id,api_id) VALUES(?,?)", permission, next++);
      }
    }
    String[] codes = {"LOGIN", "MTR", "MTRC", "TC", "TE", "TD", "TCM"};
    for (int index = 0; index < codes.length; index++) {
      long id = 100 + index;
      jdbc.update(
          "INSERT INTO permissions(id,system_id,code,name,type,enabled) VALUES(?,2,?,?,'BUTTON',1)",
          id,
          codes[index],
          codes[index]);
      jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(1,?),(2,?)", id, id);
    }
    jdbc.update("UPDATE permissions SET type='API' WHERE id BETWEEN 103 AND 108");
    String[][] routes = {
      {"POST", "/terms"},
      {"PATCH", "/terms/{termId}"},
      {"DELETE", "/terms/{termId}"},
      {"PUT", "/current-term"},
      {"DELETE", "/current-term"}
    };
    for (int index = 0; index < routes.length; index++) {
      jdbc.update(
          "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
              + " VALUES(?,2,?,?,1)",
          100 + index,
          routes[index][0],
          routes[index][1]);
      jdbc.update(
          "INSERT INTO permission_apis(permission_id,api_id) VALUES(?,?)",
          index < 3 ? 103 + index : 106,
          100 + index);
    }
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(107,2,'UL','身份查询','BUTTON',1)");
    jdbc.update(
        "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
            + " VALUES(105,2,'GET','/auth/users/{userId}',1)");
    jdbc.update("INSERT INTO permission_apis VALUES(107,105)");
    jdbc.update("INSERT INTO role_permissions VALUES(1,107)");
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(108,2,'TEC','新增教师','BUTTON',1)");
    jdbc.update(
        "INSERT INTO api_resources(id,system_id,http_method,path_template,enabled)"
            + " VALUES(106,2,'POST','/teachers',1)");
    jdbc.update("INSERT INTO permission_apis VALUES(108,106),(108,105)");
    jdbc.update("INSERT INTO role_permissions VALUES(1,108),(2,108)");
    data.rolePermissions(1, 2, 3);
    // 显式安装测试操作目录；产品启动不会读取文件或重授角色。
    try (java.io.InputStream input =
        getClass().getResourceAsStream("/identity-test-operations.json")) {
      for (JsonNode operation :
          new com.fasterxml.jackson.databind.ObjectMapper().readTree(input).path("operations")) {
        jdbc.update(
            "INSERT INTO"
                + " api_operations(system_id,operation_id,http_method,path_template,requires_permission,permission_roles)"
                + " SELECT id,?,?,?,?,? FROM systems WHERE code=?",
            operation.path("operationId").asText(),
            operation.path("method").asText(),
            operation.path("path").asText(),
            operation.path("requiresPermission").asBoolean(),
            operation.has("permissionRoles") ? operation.path("permissionRoles").toString() : "[]",
            operation.path("system").asText());
      }
    }
  }

  /** 从老师既有登录协议取得课程应用受众JWT。 */
  protected String courseLogin() {
    return courseLogin("r29-employee");
  }

  /** 使用指定隔离账号取得课程令牌，便于对照多个会话。 */
  protected String courseLogin(String username) {
    return request(
            LOGIN,
            HttpMethod.POST,
            null,
            Map.of(
                "username",
                username,
                "password",
                PASSWORD,
                "systems",
                List.of("course-project-management")),
            200)
        .path("accessToken")
        .asText();
  }

  /** 管理令牌仍必须走原RBAC准入入口。 */
  protected String adminLogin() {
    return request(
            RBAC_LOGIN,
            HttpMethod.POST,
            null,
            Map.of("account", "r29-admin", "password", PASSWORD),
            200)
        .path("data")
        .path("token")
        .asText();
  }

  /** 只报告状态和安全错误，断言中不输出请求口令或令牌。 */
  protected JsonNode request(
      String path, HttpMethod method, String token, Object body, int expected) {
    HttpHeaders headers = new HttpHeaders();
    if (token != null) headers.setBearerAuth(token);
    ResponseEntity<JsonNode> response =
        http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    assertEquals(expected, response.getStatusCode().value(), path);
    return response.getBody();
  }
}
