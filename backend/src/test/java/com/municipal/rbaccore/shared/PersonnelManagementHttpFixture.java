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
import jakarta.persistence.EntityManagerFactory;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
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

/** 真实人员管理 HTTP 测试共用的隔离数据库与门禁夹具。 */
public abstract class PersonnelManagementHttpFixture extends MongoAuditFixture {
  private static final String LOGIN = "/api/auth/login";
  protected static final String USERS = "/api/users";
  protected static final String ROLES = "/api/roles";
  private static final String PASSWORD = "t11-isolated-fixture-password";
  protected static final String ROOT = "t11-root";
  protected static final String ROOT2 = "t11-root2";
  protected static final String DEPT = "t11-dept";
  private static final String CHILD_ADMIN = "t11-child-admin";
  protected static final String EMPLOYEE = "t11-employee";
  private static final String SIBLING = "t11-sibling";
  @Autowired
  TestRestTemplate http;
  @Autowired
  ObjectMapper json;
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
  UserJpaRepository users;
  @Autowired
  RoleJpaRepository roles;
  @Autowired
  PermissionJpaRepository permissions;
  @Autowired
  ApiResourceJpaRepository apis;
  @Autowired
  ApplicationSystemJpaRepository systems;
  @Autowired
  protected PlatformTransactionManager transactions;
  @Autowired
  ManagementAuthorization effective;
  @Autowired
  protected EntityManagerFactory entityManagerFactory;
  @Autowired
  protected LockObservation observedLock;
  protected long rootId;
  protected long childId;
  protected long grandchildId;
  protected long siblingId;
  protected long rootUserId;
  protected long root2UserId;
  protected long deptUserId;
  protected long childAdminUserId;
  protected long employeeUserId;
  protected long siblingUserId;
  protected long fullRoleId;
  protected long personnelRoleId;
  protected final Map<String, Long> permissionIds = new LinkedHashMap<>();

  /** 仅观察实际HTTP请求到达共同根锁的时刻，不替换仓储或鉴权实现。 */
  @TestConfiguration(proxyBeanMethods = false)
  public static class LockFixtures {
    /** 为范围变更竞争提供确定的同步点，不使用固定睡眠。 */
    @Bean
    LockObservation lockObservation() {
      return new LockObservation();
    }
  }

  /** 同步持锁事务与已经完成AOP检查的请求，实际锁仍由MySQL执行。 */
  @Aspect
  public static class LockObservation {
    public final AtomicReference<CountDownLatch> entered = new AtomicReference<>();

    /** 请求将获取数据库锁时通知夹具，之后继续执行原方法。 */
    @Before(
        "execution(*"
            + " com.municipal.rbaccore.service.port.security.MaintenanceProtection+.lock(..))")
    public void beforeLock() {
      CountDownLatch gate = entered.get();
      if (gate != null && RequestAuditFilter.current() != null) gate.countDown();
    }
  }

  /** 每例从可丢弃专库重建小样本组织与真实权限链，不使用生产初始化数据。 */
  @BeforeEach
  protected void preparePersonnel() {
    assertEquals("rbac_core_t11_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
    jdbc.execute("DROP TRIGGER IF EXISTS t11_fail_roles");
    jdbc.execute("DROP TRIGGER IF EXISTS t11_fail_move");
    // 先前用例可能留下带父级的权限或部门，先解除自引用再整表清理。
    jdbc.update("UPDATE permissions SET parent_id=NULL");
    jdbc.update("UPDATE departments SET parent_id=NULL");
    auditCollection().deleteMany(com.mongodb.client.model.Filters.empty());
    for (String table :
        List.of(
            "application_profiles",
            "bootstrap_receipts",
            "import_sources",
            // 先清理上一个用例的授权约束，解除约束成员对角色和权限的外键引用。
            "role_constraints",
            "role_inheritance",
            "user_roles",
            "role_permissions",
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
              DepartmentEntity root = departments.save(new DepartmentEntity("t11-root", "核实根部门"));
              DepartmentEntity child = new DepartmentEntity("t11-child", "工程部");
              child.moveTo(root);
              departments.save(child);
              DepartmentEntity grandchild = new DepartmentEntity("t11-grandchild", "道路组");
              grandchild.moveTo(child);
              departments.save(grandchild);
              DepartmentEntity sibling = new DepartmentEntity("t11-sibling", "财务部");
              sibling.moveTo(root);
              departments.save(sibling);
              rootId = root.getId();
              childId = child.getId();
              grandchildId = grandchild.getId();
              siblingId = sibling.getId();
              ApplicationSystemEntity system =
                  systems.save(new ApplicationSystemEntity("rbac", "权限管理系统"));
              for (Map.Entry<String, List<RbacCatalog.Route>> entry :
                  RbacCatalog.definitions().entrySet()) {
                PermissionEntity permission =
                    new PermissionEntity(
                        system, entry.getKey(), entry.getKey(), PermissionType.BUTTON);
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
    fullRoleId = role("t11-full", new ArrayList<>(permissionIds.values()), true);
    personnelRoleId =
        role(
            "t11-personnel",
            List.of(
                permissionIds.get("rbac.users.read"),
                permissionIds.get("rbac.departments.tree.read"),
                permissionIds.get("rbac.users.roles.read"),
                permissionIds.get("rbac.users.roles.candidates.read"),
                permissionIds.get("rbac.users.roles.write"),
                permissionIds.get("rbac.users.disable"),
                permissionIds.get("rbac.users.department.write")),
            true);
    rootUserId = account(ROOT, rootId, List.of(fullRoleId));
    root2UserId = account(ROOT2, rootId, List.of(fullRoleId));
    deptUserId = account(DEPT, childId, List.of(personnelRoleId));
    childAdminUserId =
        account(
            CHILD_ADMIN,
            childId,
            List.of(
                role(
                    "t11-child-k",
                    List.of(
                        permissionIds.get("rbac.users.read"),
                        permissionIds.get("rbac.users.roles.write"),
                        permissionIds.get("rbac.resources.read"),
                        permissionIds.get("rbac.resources.write"),
                        permissionIds.get("rbac.roles.read"),
                        permissionIds.get("rbac.roles.write"),
                        permissionIds.get("rbac.roles.permissions.write")),
                    true)));
    employeeUserId = account(EMPLOYEE, grandchildId, List.of());
    siblingUserId = account(SIBLING, siblingId, List.of());
  }

  /** 为安全边界构造不同权限共享同路径的真实关联，不作为生产初始化。 */
  protected long permission(String code, boolean foreign) {
    return new TransactionTemplate(transactions)
        .execute(
            transaction -> {
              ApplicationSystemEntity system =
                  foreign
                      ? systems.save(new ApplicationSystemEntity(code, "测试外系统"))
                      : systems.findAll().getFirst();
              PermissionEntity permission =
                  new PermissionEntity(system, code, code, PermissionType.BUTTON);
              if (foreign)
                permission.mapApi(apis.save(new ApiResourceEntity(system, "GET", USERS)));
              else
                permission.mapApi(
                    apis.findAll().stream()
                        .filter(
                            api ->
                                api.getHttpMethod().equals("GET")
                                    && api.getPathTemplate().equals(USERS))
                        .findFirst()
                        .orElseThrow());
              return permissions.save(permission).getId();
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
      Collections.sort(statuses);
      return statuses;
    } finally {
      executor.shutdownNow();
    }
  }

  /** 完整K只统计共同根下启用且具备全部维护能力的用户。 */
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

  /** 角色以真实JPA权限关联建立，名称本身不产生授权。 */
  protected long role(String code, List<Long> ids, boolean enabled) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              RoleEntity role = new RoleEntity(code, code);
              role.setManagementLevel(
                  code.equals("t11-full")
                          || code.equals("t11-backup")
                          || code.equals("t11-partial-operator")
                      ? 5
                      : code.equals("t11-personnel") ? 3 : 2);
              for (Long id : ids) role.grantPermission(permissions.findById(id).orElseThrow());
              // 本用例的受控操作员另有显式登录资格；空角色仍保持空权限。
              if (!ids.isEmpty())
                role.grantPermission(
                    permissions.findById(permissionIds.get("rbac.login")).orElseThrow());
              role.setEnabled(enabled);
              return roles.save(role).getId();
            });
  }

  /** 测试账号沿真实JPA关系建立，部门决定管理范围。 */
  protected long account(String username, long departmentId, List<Long> roleIds) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              UserEntity user =
                  new UserEntity(
                      username,
                      encoder.encode(PASSWORD),
                      username,
                      departments.findById(departmentId).orElseThrow(),
                      true);
              for (Long roleId : roleIds) user.assignRole(roles.findById(roleId).orElseThrow());
              return users.save(user).getId();
            });
  }

  /** 读取与写入返回均对照已提交数据库，防止仅检查ID漏掉姓名工号映射。 */
  protected void assertStoredUser(JsonNode person, long userId) {
    Map<String, Object> stored =
        jdbc.queryForMap("SELECT id,username,name,department_id FROM users WHERE id=?", userId);
    assertEquals(((Number) stored.get("id")).longValue(), person.get("id").asLong());
    assertEquals(stored.get("username"), person.get("username").asText());
    String storedName = (String) stored.get("name");
    assertNotEquals(storedName, person.get("name").asText());
    assertEquals(protection.decrypt("personnel-name", storedName), person.get("name").asText());
    assertEquals(
        ((Number) stored.get("department_id")).longValue(), person.get("departmentId").asLong());
    assertEquals(
        jdbc.queryForObject("SELECT enabled FROM users WHERE id=?", Boolean.class, userId)
            .booleanValue(),
        person.get("enabled").asBoolean());
  }

  /** 从已提交数据库核对整体替换结果，不依靠内存对象。 */
  protected List<Long> savedRoleIds(long userId) {
    return jdbc.queryForList(
        "SELECT role_id FROM user_roles WHERE user_id=? ORDER BY role_id", Long.class, userId);
  }

  /** JSON数组转换为可比较的ID列表。 */
  protected List<Long> longs(JsonNode array) {
    List<Long> values = new ArrayList<>();
    array.forEach(node -> values.add(node.asLong()));
    return values;
  }

  /** 路径构造集中，保持实际URL与已评审模板一致。 */
  protected String userRoles(long id) {
    return USERS + "/" + id + "/roles";
  }

  /** 候选路径只携带目标人员ID，不提交前端范围。 */
  protected String assignable(long id) {
    return USERS + "/" + id + "/assignable-roles";
  }

  /** 停用使用人员状态资源，不提供恢复路由。 */
  protected String status(long id) {
    return USERS + "/" + id + "/status";
  }

  /** 调动使用单一部门归属替换接口。 */
  protected String department(long id) {
    return USERS + "/" + id + "/department";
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
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (token != null) headers.set("Authorization", token);
    return http.exchange(
        URI.create(http.getRootUri() + path),
        HttpMethod.valueOf(method),
        new HttpEntity<>(payload == null ? null : json.writeValueAsString(payload), headers),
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
