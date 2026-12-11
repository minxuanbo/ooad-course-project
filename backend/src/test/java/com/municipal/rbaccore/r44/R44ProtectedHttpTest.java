package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ImportSourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 通过真实 HTTP 与 MySQL 验证人员保护仍保留授权查询及拒绝审计。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-runtime-test")
@ActiveProfiles("core-http-test")
class R44ProtectedHttpTest {
  private static final String LOGIN = "/api/auth/login";
  private static final String USERS = "/api/users";
  private static final String USERNAME = "r44-http";
  private static final String PHONE = "00042424242";
  private static final String PASSWORD = "r44-fictitious-password";
  private static final String NAME = "虚构验收%人员";
  private static final String FIRST_NEW_ACCOUNT = "r44-new-one";
  private static final String SECOND_NEW_ACCOUNT = "r44-new-two";

  @Autowired
  EntityManager entities;

  @Autowired
  TransactionTemplate transactions;

  @Autowired
  PasswordEncoder passwords;

  @Autowired
  JdbcTemplate jdbc;

  @Autowired
  TestRestTemplate http;

  /** 真正的登录、查询与请求审计均继续执行，三类不可信事实均拒绝。 */
  @Test
  @DisplayName("TC-R44 双入口登录、字面姓名查询和完整性拒绝审计")
  void R44_ValidRequestsAndIntegrityRejections() {
    Fixture fixture = transactions.execute(status -> createFixture());
    try {
      ResponseEntity<JsonNode> byNumber = login(USERNAME, PASSWORD);
      assertEquals(200, byNumber.getStatusCode().value());
      ResponseEntity<JsonNode> byPhone = login(PHONE, PASSWORD);
      assertEquals(200, byPhone.getStatusCode().value());
      assertEquals(byNumber.getBody().path("data").path("user"),
          byPhone.getBody().path("data").path("user"));
      assertEquals(401, login(PHONE, "invalid-password").getStatusCode().value());

      HttpHeaders headers = new HttpHeaders();
      headers.setBearerAuth(byPhone.getBody().path("data").path("token").asText());
      ResponseEntity<JsonNode> listed = http.exchange(USERS + "?q={keyword}", HttpMethod.GET,
          new HttpEntity<>(headers), JsonNode.class, "%人");
      assertEquals(200, listed.getStatusCode().value());
      JsonNode results = listed.getBody().path("data");
      assertEquals(1, results.path("total").asLong());
      assertEquals(NAME, results.path("items").get(0).path("name").asText());
      assertNotEquals(NAME, jdbc.queryForObject(
          "SELECT name FROM users WHERE id=?", String.class, fixture.userId()));

      jdbc.update("UPDATE users SET enabled=FALSE WHERE id=?", fixture.userId());
      assertRejectedAndAudited(login(USERNAME, PASSWORD));
      jdbc.update("UPDATE users SET enabled=TRUE WHERE id=?", fixture.userId());

      jdbc.update("DELETE FROM user_roles WHERE user_id=? AND role_id=?",
          fixture.userId(), fixture.roleId());
      assertRejectedAndAudited(login(USERNAME, PASSWORD));
      jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)",
          fixture.userId(), fixture.roleId());

      jdbc.update("DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
          fixture.roleId(), fixture.loginPermissionId());
      assertRejectedAndAudited(login(USERNAME, PASSWORD));
    } finally {
      removeFixture(fixture);
    }
  }

  /** 并发撞号只有一次提交，RBAC2 回滚保留已提交的有效授权签名。 */
  @Test
  @DisplayName("TC-R44 并发新增员工与约束失败后的签名保持一致")
  void R44_ConcurrentCreateAndRejectedGrantAreAtomic() throws Exception {
    Fixture fixture = transactions.execute(status -> createFixture());
    try {
      ResponseEntity<JsonNode> loggedIn = login(USERNAME, PASSWORD);
      assertEquals(200, loggedIn.getStatusCode().value());
      HttpHeaders headers = new HttpHeaders();
      headers.setBearerAuth(loggedIn.getBody().path("data").path("token").asText());

      CountDownLatch ready = new CountDownLatch(2);
      CountDownLatch start = new CountDownLatch(1);
      ExecutorService workers = Executors.newFixedThreadPool(2);
      try {
        Future<Integer> first = workers.submit(
            () -> createEmployee(fixture, FIRST_NEW_ACCOUNT, headers, ready, start));
        Future<Integer> second = workers.submit(
            () -> createEmployee(fixture, SECOND_NEW_ACCOUNT, headers, ready, start));
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        List<Integer> outcomes = List.of(first.get(30, TimeUnit.SECONDS),
            second.get(30, TimeUnit.SECONDS)).stream().sorted().toList();
        assertEquals(List.of(201, 409), outcomes);
      } finally {
        start.countDown();
        workers.shutdownNow();
      }
      List<Long> ids = jdbc.queryForList("SELECT id FROM users WHERE username IN (?,?)",
          Long.class, FIRST_NEW_ACCOUNT, SECOND_NEW_ACCOUNT);
      assertEquals(1, ids.size());
      long userId = ids.getFirst();
      assertNotEquals("00044123456",
          jdbc.queryForObject("SELECT phone FROM users WHERE id=?", String.class, userId));
      String passwordHash = jdbc.queryForObject(
          "SELECT password_hash FROM users WHERE id=?", String.class, userId);
      assertTrue(passwords.matches("r44-created-employee", passwordHash));

      List<Long> roleIds = transactions.execute(status -> {
        RoleEntity first = new RoleEntity("r44-extra-a", "虚构角色 A");
        RoleEntity second = new RoleEntity("r44-extra-b", "虚构角色 B");
        entities.persist(first);
        entities.persist(second);
        return List.of(first.getId(), second.getId());
      });
      jdbc.update("INSERT INTO role_constraints(name,relation_kind,rule_type)"
          + " VALUES('r44-test-mutex','USER_ROLE','MUTEX')");
      long rule = jdbc.queryForObject(
          "SELECT id FROM role_constraints WHERE name='r44-test-mutex'", Long.class);
      for (Long roleId : roleIds) {
        jdbc.update("INSERT INTO role_constraint_roles(constraint_id,role_id,required_member)"
            + " VALUES(?,?,FALSE)", rule, roleId);
      }
      String endpoint = USERS + "/" + userId + "/roles";
      ResponseEntity<JsonNode> allowed = http.exchange(endpoint, HttpMethod.PUT,
          new HttpEntity<>(Map.of("ids", List.of(roleIds.getFirst())), headers), JsonNode.class);
      assertEquals(200, allowed.getStatusCode().value());
      String signature = jdbc.queryForObject(
          "SELECT roles_signature FROM users WHERE id=?", String.class, userId);

      ResponseEntity<JsonNode> denied = http.exchange(endpoint, HttpMethod.PUT,
          new HttpEntity<>(Map.of("ids", roleIds), headers), JsonNode.class);
      assertEquals(409, denied.getStatusCode().value());
      assertEquals("RBAC_CONSTRAINT_VIOLATION", denied.getBody().path("code").asText());
      assertEquals(signature, jdbc.queryForObject(
          "SELECT roles_signature FROM users WHERE id=?", String.class, userId));
      assertEquals(List.of(roleIds.getFirst()),
          jdbc.queryForList("SELECT role_id FROM user_roles WHERE user_id=?", Long.class, userId));
      assertEquals(200, http.exchange(endpoint, HttpMethod.GET,
          new HttpEntity<>(headers), JsonNode.class).getStatusCode().value());
    } finally {
      jdbc.update("DELETE FROM role_constraints WHERE name='r44-test-mutex'");
      jdbc.update("DELETE ur FROM user_roles ur JOIN users u ON ur.user_id=u.id"
          + " WHERE u.username IN (?,?)", FIRST_NEW_ACCOUNT, SECOND_NEW_ACCOUNT);
      jdbc.update("DELETE FROM users WHERE username IN (?,?)", FIRST_NEW_ACCOUNT, SECOND_NEW_ACCOUNT);
      jdbc.update("DELETE FROM roles WHERE code IN ('r44-extra-a','r44-extra-b')");
      removeFixture(fixture);
    }
  }

  /** 同步起跑的两次请求走实际新增接口以及项目共同根锁。 */
  private int createEmployee(Fixture fixture, String account, HttpHeaders headers,
      CountDownLatch ready, CountDownLatch start) throws InterruptedException {
    ready.countDown();
    if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("并发测试未同步起跑");
    return http.exchange(USERS, HttpMethod.POST, new HttpEntity<>(Map.of(
        "username", account, "password", "r44-created-employee", "name", "虚构并发人员",
        "departmentId", fixture.departmentId(), "phone", "00044123456"), headers),
        JsonNode.class).getStatusCode().value();
  }

  /** 清理独立的虚构人员、角色及路由夹具。 */
  private void removeFixture(Fixture fixture) {
    jdbc.update("DELETE FROM authorization_logs WHERE user_id=? OR username=?",
        fixture.userId(), USERNAME);
    jdbc.update("DELETE FROM user_roles WHERE user_id=?", fixture.userId());
    jdbc.update("DELETE FROM users WHERE id=?", fixture.userId());
    jdbc.update("DELETE FROM role_permissions WHERE role_id=?", fixture.roleId());
    jdbc.update("DELETE FROM roles WHERE id=?", fixture.roleId());
    jdbc.update("DELETE pa FROM permission_apis pa JOIN permissions p ON pa.permission_id=p.id"
        + " WHERE p.system_id=?", fixture.systemId());
    jdbc.update("DELETE FROM permissions WHERE system_id=?", fixture.systemId());
    jdbc.update("DELETE FROM api_resources WHERE system_id=?", fixture.systemId());
    jdbc.update("DELETE FROM systems WHERE id=?", fixture.systemId());
    jdbc.update("DELETE FROM import_sources WHERE department_id=?", fixture.departmentId());
    jdbc.update("DELETE FROM departments WHERE id=?", fixture.departmentId());
  }

  /** 使用运行 JPA 装配建立独立组织、真实端点和可读人员主体。 */
  private Fixture createFixture() {
    DepartmentEntity department = new DepartmentEntity("r44-http-root", "虚构验收部门");
    department.setType(DepartmentType.HEADQUARTERS);
    entities.persist(department);
    entities.persist(ImportSourceEntity.organization("总公司", 1, "r44", "[]", department));

    ApplicationSystemEntity application = new ApplicationSystemEntity(RbacCatalog.SYSTEM_CODE, "虚构 RBAC");
    entities.persist(application);
    RoleEntity role = new RoleEntity("r44-http-role", "虚构验收角色");
    PermissionEntity login = grant(application, role, RbacCatalog.LOGIN_CODE, "POST", LOGIN);
    role.setManagementLevel(5);
    grant(application, role, "rbac.users.create", "POST", USERS);
    int number = 0;
    for (RbacCatalog.Route route : RbacCatalog.maintenanceRoutes()) {
      grant(application, role, "r44-maintenance-" + ++number, route.method(), route.path());
    }
    entities.persist(role);

    UserEntity user = new UserEntity(USERNAME, passwords.encode(PASSWORD), NAME, department, true);
    user.updateProfile(PHONE, null);
    user.assignRole(role);
    entities.persist(user);
    return new Fixture(user.getId(), role.getId(), department.getId(), application.getId(), login.getId());
  }

  /** 授权来自实际资源映射，角色名称本身没有登录权。 */
  private PermissionEntity grant(ApplicationSystemEntity application, RoleEntity role,
      String code, String method, String path) {
    ApiResourceEntity route = new ApiResourceEntity(application, method, path);
    entities.persist(route);
    PermissionEntity permission = new PermissionEntity(application, code, code, PermissionType.API);
    permission.mapApi(route);
    entities.persist(permission);
    role.grantPermission(permission);
    return permission;
  }

  /** 登录直接走产品 HTTP 路由。 */
  private ResponseEntity<JsonNode> login(String account, String password) {
    return http.postForEntity(LOGIN, Map.of("account", account, "password", password), JsonNode.class);
  }

  /** 请求只得到统一错误且审计记录拒绝，不披露哪个事实被改变。 */
  private void assertRejectedAndAudited(ResponseEntity<JsonNode> response) {
    assertEquals(500, response.getStatusCode().value());
    assertEquals("PERSONNEL_DATA_INVALID", response.getBody().path("code").asText());
    assertTrue(response.getBody().path("data").isNull());
    String requestId = response.getHeaders().getFirst("X-Request-Id");
    Map<String, Object> audit = jdbc.queryForMap(
        "SELECT allowed,reason FROM authorization_logs WHERE request_id=?", requestId);
    assertFalse((Boolean) audit.get("allowed"));
    assertEquals("PERSONNEL_DATA_INVALID", audit.get("reason"));
  }

  /** 保存夹具的内部标识，以便测试退出后仅删除自己创建的行。 */
  private record Fixture(long userId, long roleId, long departmentId, long systemId, long loginPermissionId) {}
}
