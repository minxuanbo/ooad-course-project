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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 在独立MySQL测试库准备资源目录、角色授权和根锁观察点。 */
public abstract class ResourceContractFixture extends MongoAuditFixture {
  protected static final String LOGIN = "/api/auth/login";
  protected static final String SYSTEMS = "/api/systems";
  protected static final String TREE = "/api/permissions/tree";
  protected static final String APIS = "/api/api-resources";
  protected static final String PERMISSIONS = "/api/permissions";
  protected static final String USERS = "/api/users";
  protected static final String LOGS = "/api/authorization-logs";
  protected static final String PASSWORD = "t07-fixture-password";
  @Autowired
  private TestRestTemplate http;
  @Autowired
  private ObjectMapper json;
  @Autowired
  protected JdbcTemplate jdbc;

  @Autowired
  protected PersonnelProtection protection;

  /** 以当前测试上下文的技术配置准备合法的虚构数据变更。 */
  protected ProtectedFixtureData fixtureData() {
    return new ProtectedFixtureData(jdbc, protection);
  }
  @Autowired
  private PasswordEncoder encoder;
  @Autowired
  protected DepartmentJpaRepository departments;
  @Autowired
  protected UserJpaRepository users;
  @Autowired
  protected RoleJpaRepository roles;
  @Autowired
  protected PermissionJpaRepository permissions;
  @Autowired
  protected ApiResourceJpaRepository apis;
  @Autowired
  protected ApplicationSystemJpaRepository systems;
  @Autowired
  protected PlatformTransactionManager transactions;
  @Autowired
  protected ManagementAuthorization effective;
  @Autowired
  private LockObservation observedLock;
  protected long systemId;
  protected long rootId;
  protected long childId;
  protected final Map<String, Long> permissionIds = new HashMap<>();
  protected final Map<RbacCatalog.Route, Long> apiIds = new HashMap<>();

  /** 测试仅观察真实根锁入口，不替换仓储、权限计算或数据库。 */
  @TestConfiguration(proxyBeanMethods = false)
  public static class LockFixtures {
    /** 为并发测试提供确定的“已完成AOP、将等待根锁”同步点。 */
    @Bean
    LockObservation lockObservation() {
      return new LockObservation();
    }
  }

  /** 同步实际HTTP请求和数据库写事务，避免用固定睡眠模拟竞争。 */
  @Aspect
  static class LockObservation {
    private final AtomicReference<CountDownLatch> entered = new AtomicReference<>();

    /** 只通知测试等待点，实际加锁和事务仍执行原实现。 */
    @Before(
        "execution(*"
            + " com.municipal.rbaccore.service.port.security.MaintenanceProtection+.lock(..))")
    public void beforeLock() {
      CountDownLatch gate = entered.get();
      if (gate != null && RequestAuditFilter.current() != null) gate.countDown();
    }
  }

  /** 每项测试使用独立提交的小型授权夹具，不复用产品初始化或关闭外键。 */
  @BeforeEach
  protected void prepareIsolatedCatalog() {
    assertEquals("rbac_core_t07_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
    jdbc.execute("DROP TRIGGER IF EXISTS t07_fail_mapping");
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
    permissionIds.clear();
    apiIds.clear();
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              DepartmentEntity root = departments.save(new DepartmentEntity("t07-root", "测试共同根"));
              DepartmentEntity child = new DepartmentEntity("t07-child", "测试子部门");
              child.moveTo(root);
              departments.save(child);
              rootId = root.getId();
              childId = child.getId();
              ApplicationSystemEntity system =
                  systems.save(new ApplicationSystemEntity("rbac", "RBAC权限管理系统"));
              systemId = system.getId();
              RoleEntity admin = roles.save(new RoleEntity("t07-admin", "可改名的完整维护者"));
              admin.setManagementLevel(5);
              PermissionEntity menu =
                  permissions.save(
                      new PermissionEntity(system, "rbac.workspace", "导航容器", PermissionType.MENU));
              permissionIds.put("rbac.workspace", menu.getId());
              for (Map.Entry<String, List<RbacCatalog.Route>> definition :
                  RbacCatalog.definitions().entrySet()) {
                PermissionEntity permission =
                    new PermissionEntity(
                        system, definition.getKey(), definition.getKey(), PermissionType.BUTTON);
                permission.moveTo(menu);
                for (RbacCatalog.Route route : definition.getValue()) {
                  ApiResourceEntity api =
                      apis.save(new ApiResourceEntity(system, route.method(), route.path()));
                  permission.mapApi(api);
                  apiIds.put(route, api.getId());
                }
                permissions.save(permission);
                permissionIds.put(definition.getKey(), permission.getId());
                admin.grantPermission(permission);
              }
              UserEntity user =
                  new UserEntity("t07-admin", encoder.encode(PASSWORD), "测试维护者", root, true);
              user.assignRole(admin);
              users.save(user);
              jdbc.update(
                  "INSERT INTO import_sources(source_type,source_key,source_json,department_id)"
                      + " VALUES('ORGANIZATION','总公司',?,?)",
                  protection.encrypt("personnel-source", "[]"), rootId);
            });
  }

  /** 少量测试权限仅用于隔离库，不登记到产品初始化清单。 */
  protected long extraPermission(String code, PermissionType type, List<Long> ids) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              PermissionEntity permission =
                  new PermissionEntity(systems.findById(systemId).orElseThrow(), code, code, type);
              for (Long id : ids) permission.mapApi(apis.findById(id).orElseThrow());
              return permissions.save(permission).getId();
            });
  }

  /** 以独立角色构造明确的当前有效授权，不用角色名称推断能力。 */
  protected void account(String username, long departmentId, List<Long> ids) {
    new TransactionTemplate(transactions)
        .executeWithoutResult(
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
                      "测试人员",
                      departments.findById(departmentId).orElseThrow(),
                      true);
              user.assignRole(role);
              users.save(user);
            });
  }

  /** 查询已提交的关系真值，不以当前候选页作为全部已选项。 */
  protected List<Long> savedApiIds(long permissionId) {
    return jdbc.queryForList(
        "SELECT api_id FROM permission_apis WHERE permission_id=? ORDER BY api_id",
        Long.class,
        permissionId);
  }

  /** 使用服务端路径模板对应的实际对象地址。 */
  protected String mapping(long permissionId) {
    return PERMISSIONS + "/" + permissionId + "/apis";
  }

  /** 每个失败保留标准外壳，不泄漏口令或SQL内部信息。 */
  protected void assertError(ResponseEntity<String> response, int status, String code)
      throws Exception {
    assertEquals(status, response.getStatusCode().value(), () -> "实际响应=" + response.getBody());
    JsonNode body = json.readTree(response.getBody());
    assertEquals(code, body.get("code").asText());
    assertTrue(body.get("data").isNull());
    assertFalse(response.getBody().contains(PASSWORD));
    assertFalse(response.getBody().contains("SQL"));
  }

  /** 测试身份必须来自实际登录，不能直接注入用户ID绕过准入。 */
  protected String token(String username) throws Exception {
    ResponseEntity<String> response =
        request("POST", LOGIN, null, Map.of("account", username, "password", PASSWORD));
    assertEquals(200, response.getStatusCode().value());
    return "Bearer " + data(response).get("token").asText();
  }

  /** 发送已编码URI，避免测试客户端再次编码查询条件。 */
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

  /** 成功外壳必须包含可解析数据，不以裸实体替代VO。 */
  protected JsonNode data(ResponseEntity<String> response) throws Exception {
    assertEquals(200, response.getStatusCode().value());
    JsonNode body = json.readTree(response.getBody());
    assertEquals("OK", body.get("code").asText());
    return body.get("data");
  }

  /** 设置当前根锁待测请求的观察点，传入空值时清除观察。 */
  protected void observeRootLock(CountDownLatch entered) {
    observedLock.entered.set(entered);
  }
}
