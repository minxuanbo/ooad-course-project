package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.infrastructure.web.RequestAuditFilter;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.http.*;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 真实角色管理 HTTP 测试共用的隔离数据库、权限和锁观察夹具。 */
public abstract class RoleManagementHttpFixture extends MongoAuditFixture {
  private static final String LOGIN = "/api/auth/login";
  protected static final String ROLES = "/api/roles";
  protected static final String USERS = "/api/users";
  protected static final String LOGS = "/api/authorization-logs";
  protected static final String TREE = "/api/permissions/tree";
  protected static final String PERMISSIONS = "/api/permissions";
  private static final String PASSWORD = "t09-isolated-fixture-password";
  @Autowired
  TestRestTemplate http;
  @Autowired
  protected ObjectMapper json;
  @Autowired
  protected JdbcTemplate jdbc;

  @Autowired
  protected PersonnelProtection protection;

  /** 以当前测试上下文的技术配置准备合法的虚构数据变更。 */
  protected ProtectedFixtureData fixtureData() {
    return new ProtectedFixtureData(jdbc, protection);
  }
  @Autowired
  PasswordEncoder encoder;
  @Autowired
  protected DepartmentJpaRepository departments;
  @Autowired
  protected UserJpaRepository users;
  @Autowired
  protected RoleJpaRepository roles;
  @Autowired
  protected PermissionJpaRepository permissions;
  @Autowired
  ApiResourceJpaRepository apis;
  @Autowired
  protected ApplicationSystemJpaRepository systems;
  @Autowired
  protected PlatformTransactionManager transactions;
  @Autowired
  protected ManagementAuthorization effective;
  @Autowired
  protected LockObservation observedLock;
  @Autowired
  protected RoleCountObservation observedCount;
  protected long systemId;
  protected long rootId;
  protected long childId;
  protected long adminRoleId;
  protected final Map<String, Long> permissionIds = new LinkedHashMap<>();

  /** 并发同步只观察真实锁入口，不替换数据库或鉴权实现。 */
  @TestConfiguration(proxyBeanMethods = false)
  public static class LockFixtures {
    /** 提供HTTP通过AOP后即将取得共同根锁的确定同步点。 */
    @Bean
    LockObservation lockObservation() {
      return new LockObservation();
    }

    /** 提供计数后、查询页之前的确定同步点。 */
    @Bean
    RoleCountObservation roleCountObservation() {
      return new RoleCountObservation();
    }
  }

  /** 锁观察器避免测试依靠固定睡眠碰运气。 */
  @Aspect
  public static class LockObservation {
    public final AtomicReference<CountDownLatch> entered = new AtomicReference<>();

    /** 通知测试线程后继续执行实际根锁。 */
    @Before(
        "execution(*"
            + " com.municipal.rbaccore.service.port.security.MaintenanceProtection+.lock(..))")
    public void beforeLock() {
      CountDownLatch latch = entered.get();
      if (latch != null && RequestAuditFilter.current() != null) latch.countDown();
    }
  }

  /** 计数完成后暂停读请求，让写请求在两次查询之间提交。 */
  @Aspect
  public static class RoleCountObservation {
    public final AtomicReference<PagePause> pause = new AtomicReference<>();

    /** 只暂停由测试标记的角色分页计数。 */
    @AfterReturning(
        "execution(* org.springframework.data.jpa.repository.JpaSpecificationExecutor+.count(..))"
            + " && this(com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository)")
    public void afterCount() throws InterruptedException {
      PagePause current = pause.getAndSet(null);
      if (current != null) {
        current.counted().countDown();
        assertTrue(current.resume().await(10, TimeUnit.SECONDS));
      }
    }
  }

  /** 读线程通知计数完成，写入提交后再放行读线程。 */
  public record PagePause(CountDownLatch counted, CountDownLatch resume) {}

  /** 每例从可丢弃专库重建少量真实关联，不使用生产初始化或旧业务数据。 */
  @BeforeEach
  protected void prepareRoles() {
    assertEquals("rbac_core_t09_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
    jdbc.execute("DROP TRIGGER IF EXISTS t09_fail_permission");
    jdbc.execute("DROP TRIGGER IF EXISTS t09_fail_role");
    jdbc.update("UPDATE permissions SET parent_id=NULL");
    auditCollection().deleteMany(com.mongodb.client.model.Filters.empty());
    for (String table :
        List.of(
            "application_profiles",
            "bootstrap_receipts",
            "import_sources",
            "user_roles",
            "role_permissions",
            "role_inheritance",
            "role_constraints",
            "permission_apis",
            "users",
            "roles",
            "permissions",
            "api_resources",
            "systems")) jdbc.update("DELETE FROM " + table);
    jdbc.update("UPDATE departments SET parent_id=NULL");
    jdbc.update("DELETE FROM departments");
    permissionIds.clear();
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              DepartmentEntity root = departments.save(new DepartmentEntity("t09-root", "核实根部门"));
              DepartmentEntity child = new DepartmentEntity("t09-child", "测试子部门");
              child.moveTo(root);
              departments.save(child);
              rootId = root.getId();
              childId = child.getId();
              ApplicationSystemEntity system =
                  systems.save(new ApplicationSystemEntity("rbac", "权限管理系统"));
              systemId = system.getId();
              PermissionEntity menu =
                  permissions.save(
                      new PermissionEntity(system, "rbac.workspace", "父菜单", PermissionType.MENU));
              permissionIds.put("rbac.workspace", menu.getId());
              for (Map.Entry<String, List<RbacCatalog.Route>> entry :
                  RbacCatalog.definitions().entrySet()) {
                PermissionEntity permission =
                    new PermissionEntity(
                        system, entry.getKey(), entry.getKey(), PermissionType.BUTTON);
                permission.moveTo(menu);
                for (RbacCatalog.Route route : entry.getValue()) {
                  permission.mapApi(
                      apis.save(new ApiResourceEntity(system, route.method(), route.path())));
                }
                permissions.save(permission);
                permissionIds.put(entry.getKey(), permission.getId());
              }
              jdbc.update(
                  "INSERT INTO import_sources(source_type,source_key,source_json,department_id)"
                      + " VALUES('ORGANIZATION','总公司',?,?)",
                  protection.encrypt("personnel-source", "[]"), rootId);
            });
    adminRoleId = account("t09-admin", rootId, new ArrayList<>(permissionIds.values()));
  }

  /** 复制实际API映射构造OR测试夹具，不依赖目录权限编码放行。 */
  protected long alternativePermission(String code, String sourceCode) {
    return alternativePermission(code, sourceCode, api -> true);
  }

  /** 选取具体API，允许构造只拥有同组一个端点的账号。 */
  protected long alternativePermission(
      String code, String sourceCode, Predicate<ApiResourceEntity> allowed) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              PermissionEntity source =
                  permissions.findById(permissionIds.get(sourceCode)).orElseThrow();
              PermissionEntity alternative =
                  new PermissionEntity(
                      systems.findById(systemId).orElseThrow(), code, code, PermissionType.BUTTON);
              source.getApis().stream().filter(allowed).forEach(alternative::mapApi);
              return permissions.save(alternative).getId();
            });
  }

  /** 同步发起两个真实HTTP请求，排序结果以消除线程调度顺序差异。 */
  protected List<Integer> concurrently(
      Callable<ResponseEntity<String>> first, Callable<ResponseEntity<String>> second)
      throws Exception {
    ExecutorService executor = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Integer>> futures = new ArrayList<>();
    try {
      for (Callable<ResponseEntity<String>> action : List.of(first, second)) {
        futures.add(
            executor.submit(
                () -> {
                  ready.countDown();
                  assertTrue(start.await(10, TimeUnit.SECONDS));
                  return action.call().getStatusCode().value();
                }));
      }
      assertTrue(ready.await(10, TimeUnit.SECONDS));
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> future : futures) statuses.add(future.get(20, TimeUnit.SECONDS));
      return statuses.stream().sorted().toList();
    } finally {
      start.countDown();
      executor.shutdownNow();
    }
  }

  /** 使用公共有效权限算法逐个核对实际根用户，不能跨用户合并能力。 */
  protected long completeAdministrators() {
    return jdbc
        .queryForList(
            "SELECT id FROM users WHERE enabled=1 AND department_id=?", Long.class, rootId)
        .stream()
        .filter(
            id ->
                effective.canEnter(id)
                    && effective.routes(id).containsAll(RbacCatalog.maintenanceRoutes()))
        .count();
  }

  /** 测试账号以真实JPA角色关系建立，名称本身不产生权限。 */
  protected long account(String username, long departmentId, List<Long> ids) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              RoleEntity role = roles.save(new RoleEntity(username, username));
              role.setManagementLevel(5);
              for (Long id : ids) role.grantPermission(permissions.findById(id).orElseThrow());
              // 本用例的受控操作员另有显式登录资格；空角色仍保持空权限。
              if (!ids.isEmpty())
                role.grantPermission(
                    permissions.findById(permissionIds.get("rbac.login")).orElseThrow());
              UserEntity user =
                  new UserEntity(
                      username,
                      encoder.encode(PASSWORD),
                      username,
                      departments.findById(departmentId).orElseThrow(),
                      true);
              user.assignRole(role);
              users.save(user);
              return role.getId();
            });
  }

  /** 从已提交数据库核对整体替换结果，不依靠内存对象。 */
  protected List<Long> savedIds(long id) {
    return jdbc.queryForList(
        "SELECT permission_id FROM role_permissions WHERE role_id=? ORDER BY permission_id",
        Long.class,
        id);
  }

  /** 路径构造集中，保持实际URL与已评审模板一致。 */
  protected String role(long id) {
    return ROLES + "/" + id;
  }

  /** 直接权限集合使用独立子资源，不能由候选页推断。 */
  protected String selected(long id) {
    return role(id) + "/permissions";
  }

  /** 创建必须经HTTP并验证201状态，不能在测试中替代待验收行为。 */
  protected long create(String token, String code, String name) throws Exception {

    return success(request("POST", ROLES, token, Map.of("code", code, "name", name)), 201)
        .get("id")
        .asLong();
  }

  /** 旧目录夹具模拟已经存在的历史归属，不能借现行创建入口建立。 */
  protected long legacyDepartmentRole(String code, String name, long departmentId) {
    jdbc.update(
        "INSERT INTO roles(code,name,enabled,role_type,owner_department_id,permissions_signature)"
            + " VALUES(?,?,1,'DEPARTMENT_CUSTOM',?,?)",
        code, name, departmentId, protection.signMembership("role-permissions", code, List.of()));
    return jdbc.queryForObject("SELECT id FROM roles WHERE code=?", Long.class, code);
  }

  /** 准入测试沿真实账号口令入口，不注入可信身份。 */
  protected ResponseEntity<String> login(String username) throws Exception {
    return request("POST", LOGIN, null, Map.of("account", username, "password", PASSWORD));
  }

  /** 只有真实登录成功才能取得后续请求的Bearer。 */
  protected String token(String username) throws Exception {
    return "Bearer " + success(login(username), 200).get("token").asText();
  }

  /** 请求使用真实随机端口，保留原始编码查询且发送严格JSON。 */
  protected ResponseEntity<String> request(String method, String path, String token, Object payload)
      throws Exception {
    return rawRequest(
        method, path, token, payload == null ? null : json.writeValueAsString(payload));
  }

  /** 原样发送请求体以覆盖服务端的格式校验。 */
  protected ResponseEntity<String> rawRequest(String method, String path, String token, String body) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (token != null) headers.set("Authorization", token);
    return http.exchange(
        URI.create(http.getRootUri() + path),
        HttpMethod.valueOf(method),
        new HttpEntity<>(body, headers),
        String.class);
  }

  /** 成功也必须有统一外壳和requestId，实体不可直接外泄。 */
  protected JsonNode success(ResponseEntity<String> response, int status) throws Exception {
    assertEquals(status, response.getStatusCode().value(), response::getBody);
    JsonNode body = json.readTree(response.getBody());
    assertEquals("OK", body.get("code").asText());
    assertFalse(body.get("requestId").asText().isBlank());
    return body.get("data");
  }

  /** 错误码与HTTP状态同时核对，失败不能泄漏密码或SQL。 */
  protected void assertError(ResponseEntity<String> response, int status, String code)
      throws Exception {
    assertEquals(status, response.getStatusCode().value(), response::getBody);
    JsonNode body = json.readTree(response.getBody());
    assertEquals(code, body.get("code").asText());
    if ("RBAC_CONSTRAINT_VIOLATION".equals(code)) {
      assertTrue(body.at("/data/conflictIds").isArray());
      assertTrue(body.at("/data/relation").isTextual());
    } else {
      assertTrue(body.get("data").isNull());
    }
    assertFalse(response.getBody().contains(PASSWORD));
    assertFalse(response.getBody().contains("SQL"));
  }
}
