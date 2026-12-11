package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.logging.JpaAuditWriter;
import com.municipal.rbaccore.infrastructure.persistence.entity.AuthorizationLogEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.AuthorizationLogJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.bootstrap.AuthorizationBootstrapUseCase;
import com.municipal.rbaccore.service.port.bootstrap.RoleBootstrapPlan;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.importing.BootstrapCredentials;
import com.municipal.rbaccore.service.port.importing.ImportUseCase;
import com.municipal.rbaccore.service.port.security.MaintenanceProtection;
import com.municipal.rbaccore.service.port.security.Managed;
import java.net.URI;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.http.*;
import org.springframework.http.ResponseEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 通用管理 HTTP 契约共享的人员、资源、会话和审计夹具。 */
public abstract class ManagementHttpFixture {
  protected static final String LOGIN = "/api/auth/login";
  protected static final String LOGOUT = "/api/auth/logout";
  protected static final String USERS = "/api/users";
  protected static final String TREE = "/api/departments/tree";
  protected static final String LOGS = "/api/authorization-logs";
  protected static final String ME = "/api/me";
  protected static final String PERMISSIONS = "/api/me/permissions";
  protected static final String PERMISSION_ITEM = "/api/permissions/";
  protected static final String UNREGISTERED = "/api/t05-unregistered";
  protected static final String UNKNOWN_ENDPOINT = "/api/r18-unknown-endpoint";
  protected static final String ACTUATOR_HEALTH = "/actuator/health";
  protected static final String ACTUATOR_METRICS = "/actuator/prometheus";
  protected static final String PASSWORD = "t05-employee-password";
  protected static final String ADMIN_PASSWORD = "t05-admin-password";

  @Autowired
  protected TestRestTemplate http;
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
  ImportUseCase importer;
  @Autowired
  protected AuthorizationBootstrapUseCase bootstrap;
  @Autowired
  PasswordEncoder encoder;
  @Autowired
  protected UserJpaRepository users;
  @Autowired
  RoleJpaRepository roles;
  @Autowired
  DepartmentJpaRepository departments;
  @Autowired
  protected PlatformTransactionManager transactions;
  @Autowired
  protected MaintenanceProtection maintenance;
  @Autowired
  protected FailureEvents failures;
  @Autowired
  protected AuditWriter auditWriter;
  @Autowired
  protected AuditQueryGateway auditQueries;
  @Autowired
  protected AuthorizationLogJpaRepository auditRows;

  @Autowired
  protected ApplicationSystemJpaRepository systems;

  protected long rootId;
  protected long departmentManagerId;
  protected String departmentManager;

  /** 测试辅助入口只在本测试上下文注册，不进入产品目录。 */
  @TestConfiguration(proxyBeanMethods = false)
  public static class Fixtures {
    public static final AuditCommitGate AUDIT_GATE = new AuditCommitGate();

    /** 同一 Spring 测试上下文只导入一次万人数据。 */
    @Bean
    PopulationInitialization populationInitialization() {
      return new PopulationInitialization();
    }

    /** 仅给日志仓储加提交门闩，不替换持久化或事务，精确安排晚提交场景。 */
    @Bean
    static BeanPostProcessor auditCommitProbe() {
      return new BeanPostProcessor() {
        /** 真实save分配ID后，在实际事务提交前交给门闩控制。 */
        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
          if (!(bean instanceof AuthorizationLogJpaRepository)) {
            return bean;
          }
          ProxyFactory proxy = new ProxyFactory();
          proxy.setTarget(bean);
          proxy.setInterfaces(AuthorizationLogJpaRepository.class);
          proxy.addAdvice(
              (MethodInterceptor)
                  invocation -> {
                    Object result = invocation.proceed();
                    if (invocation.getMethod().getName().equals("save")
                        && invocation.getArguments()[0] instanceof AuthorizationLogEntity row) {
                      AUDIT_GATE.deferCommit(row);
                    }
                    return result;
                  });
          return proxy.getProxy();
        }
      };
    }

    /** 捕获安全运维事件，以真实数据库故障验证日志降级行为。 */
    @Bean
    FailureEvents failureEvents() {
      return new FailureEvents();
    }

    /** 用实际Spring处理器验证未登记的管理入口默认拒绝。 */
    @Bean
    UnregisteredController unregisteredController() {
      return new UnregisteredController();
    }
  }

  /** 指定合成事件保存后暂停提交，其余事件及其他测试不受影响。 */
  public static final class AuditCommitGate {
    public volatile CountDownLatch stored = new CountDownLatch(0);
    public volatile CountDownLatch release = new CountDownLatch(0);

    /** 每个测试重新准备同步点，避免按线程运行速度猜测事务先后。 */
    public void arm() {
      stored = new CountDownLatch(1);
      release = new CountDownLatch(1);
    }

    /** 在实际提交回调内暂停，保证自增ID已由真实MySQL分配。 */
    void deferCommit(AuthorizationLogEntity row) {
      if (!row.getRequestId().equals("r16-delayed-commit") || release.getCount() == 0) {
        return;
      }
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            /** 放行只由测试控制；超时必须令测试失败而非留下挂起事务。 */
            @Override
            public void beforeCommit(boolean readOnly) {
              stored.countDown();
              try {
                if (!release.await(15, TimeUnit.SECONDS)) {
                  throw new AssertionError("日志事务提交门闩超时");
                }
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("日志事务提交被中断", interrupted);
              }
            }
          });
    }
  }

  /** 仅测试收集异常类型，不接收或保存原始异常与身份资料。 */
  public static class FailureEvents {
    public final java.util.concurrent.atomic.AtomicInteger count =
        new java.util.concurrent.atomic.AtomicInteger();

    /** 记录数据库日志写入失败通知的次数。 */
    @EventListener
    public void onFailure(JpaAuditWriter.WriteFailure event) {
      assertFalse(event.exceptionType().contains("SQL"));
      count.incrementAndGet();
    }
  }

  /** 此处理器不在正式源码中，不能被初始化为业务API。 */
  @RestController
  @Managed
  static class UnregisteredController {
    /** 即使处理器存在，缺少资源映射也不能直接执行。 */
    @GetMapping(UNREGISTERED)
    public Map<String, Boolean> read() {
      return Map.of("executed", true);
    }
  }

  /** 管理 HTTP 套件共享同一上下文，初始化完成后各测试类读取自己的夹具标识。 */
  @BeforeAll
  protected void preparePopulation() {
    synchronized (population) {
      if (!population.ready) {
        initializePopulation();
        population.ready = true;
      }
    }
    rootId = jdbc.queryForObject("SELECT id FROM departments WHERE parent_id IS NULL", Long.class);
    departmentManager =
        jdbc.queryForObject(
            "SELECT username FROM users WHERE position='部长' ORDER BY id LIMIT 1", String.class);
    departmentManagerId = id(departmentManager);
  }

  /** 首次授权夹具保留失败回滚和成功提交的断言。 */
  private void initializePopulation() {
    assertEquals("rbac_core_t05_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
    jdbc.update("UPDATE permissions SET parent_id=NULL");
    for (String table :
        List.of(
            "api_operations",
            "application_profiles",
            "authorization_logs",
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
    importer.importDirectory(
        TestProjectPaths.sources(), new BootstrapCredentials(PASSWORD, ADMIN_PASSWORD, "admin"));
    RoleBootstrapPlan preview = bootstrap.preview(TestProjectPaths.sources());
    assertEquals(
        Map.of("系统管理员", 1L, "公司领导", 64L, "部门经理", 106L, "项目经理", 72L, "普通员工", 9758L),
        preview.plannedCounts());
    assertEquals(10000, preview.assignments().size());
    assertEquals(0, roles.count());
    long failingUser = id("SG000005");
    jdbc.execute("DROP TRIGGER IF EXISTS t05_fail_seed");
    jdbc.execute(
        "CREATE TRIGGER t05_fail_seed BEFORE INSERT ON user_roles FOR EACH ROW BEGIN IF"
            + " NEW.user_id="
            + failingUser
            + " THEN SIGNAL SQLSTATE '23000' SET MYSQL_ERRNO=1062,MESSAGE_TEXT='T05 forced"
            + " failure'; END IF; END");
    try {
      assertEquals(
          "DATA_CONFLICT",
          assertThrows(
                  BusinessException.class, () -> bootstrap.initialize(TestProjectPaths.sources()))
              .getCode());
      assertEquals(0, roles.count());
      assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM systems", Integer.class));
      assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM permissions", Integer.class));
      assertEquals(
          0, jdbc.queryForObject("SELECT count(*) FROM bootstrap_receipts", Integer.class));
      assertEquals(10001, users.count());
    } finally {
      jdbc.execute("DROP TRIGGER t05_fail_seed");
    }
    assertEquals(10001, bootstrap.initialize(TestProjectPaths.sources()).createdAssignments());
    assertEquals(5, roles.count());
    assertEquals(10001, jdbc.queryForObject("SELECT count(*) FROM user_roles", Integer.class));
    assertEquals(42, jdbc.queryForObject("SELECT count(*) FROM api_resources", Integer.class));
    assertEquals(
        8,
        jdbc.queryForObject("SELECT count(*) FROM permissions WHERE type='MENU'", Integer.class));
    assertEquals(
        41,
        jdbc.queryForObject("SELECT count(*) FROM permissions WHERE type='BUTTON'", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM (SELECT p.id FROM permissions p LEFT JOIN permission_apis pa ON"
                + " pa.permission_id=p.id WHERE p.type='BUTTON' GROUP BY p.id HAVING"
                + " count(pa.api_id)<>1) grouped_permissions",
            Integer.class));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM systems", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id WHERE"
                + " r.code='employee'",
            Integer.class));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM bootstrap_receipts", Integer.class));
    assertEquals(
        20,
        jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_schema=DATABASE()",
            Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_schema=DATABASE() "
                + "AND table_name IN ('sessions','login_identifiers','companies')",
            Integer.class));
  }

  /** 使用不含真实人员和秘密的合法安全事件调用生产日志入口。 */
  protected AuditEvent snapshotEvent(String username, String requestId) {
    return new AuditEvent(
        null, username, "AUTHORIZATION", true, requestId, "ALLOWED", "GET", LOGS, 200);
  }

  /** 对照数据库真值检查身份映射，避免两个空对象相等掩盖姓名和工号丢失。 */
  protected void assertStoredIdentity(JsonNode identity, String username) {
    Map<String, Object> stored =
        jdbc.queryForMap(
            "SELECT u.id,u.username,u.name,u.department_id,d.name AS department_name"
                + " FROM users u JOIN departments d ON d.id=u.department_id WHERE u.username=?",
            username);
    assertEquals(((Number) stored.get("id")).longValue(), identity.get("id").asLong());
    assertEquals(stored.get("username"), identity.get("username").asText());
    assertEquals(protection.decrypt("personnel-name", (String) stored.get("name")),
        identity.get("name").asText());
    assertEquals(
        ((Number) stored.get("department_id")).longValue(), identity.get("departmentId").asLong());
    assertEquals(stored.get("department_name"), identity.get("departmentName").asText());
    assertEquals(
        jdbc.queryForObject("SELECT enabled FROM users WHERE username=?", Boolean.class, username)
            .booleanValue(),
        identity.get("enabled").asBoolean());
  }

  /** 读出已知测试人员的手机号，用于拨测登录，不记入日志。 */
  protected String fixturePhone(String username) {
    return protection.decrypt("personnel-phone", jdbc.queryForObject(
        "SELECT phone FROM users WHERE username=?", String.class, username));
  }

  /** 已知账号的内部ID查询仅用于测试夹具，不从姓名推断身份。 */
  protected long id(String username) {
    return jdbc.queryForObject("SELECT id FROM users WHERE username=?", Long.class, username);
  }

  /** 返回真实HTTP响应，URI已编码，不由客户端再次编码查询条件。 */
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

  /** 统一响应必须可解析且不以测试注入身份跳过实际登录。 */
  protected JsonNode body(ResponseEntity<String> response) throws Exception {
    return json.readTree(response.getBody());
  }

  /** 成功登录才取得实际Bearer令牌。 */
  protected JsonNode loginData(String account, String password) throws Exception {
    ResponseEntity<String> response =
        request("POST", LOGIN, null, Map.of("account", account, "password", password));
    assertEquals(200, response.getStatusCode().value(), () -> "登录失败状态=" + response.getStatusCode());
    return body(response).get("data");
  }

  /** 每次测试使用真实登录产生的身份，不传客户端userId。 */
  protected String token(String account, String password) throws Exception {
    return "Bearer " + loginData(account, password).get("token").asText();
  }

  /** 固定requestId下必须恰好一条最小记录。 */
  protected void assertOneLog(ResponseEntity<String> response, String event, boolean allowed) {
    String requestId = response.getHeaders().getFirst("X-Request-Id");
    assertNotNull(requestId);
    List<Map<String, Object>> records =
        jdbc.queryForList(
            "SELECT event_type,allowed FROM authorization_logs WHERE request_id=?", requestId);
    assertEquals(1, records.size());
    assertEquals(event, records.getFirst().get("event_type"));
    assertEquals(allowed, records.getFirst().get("allowed"));
  }

  /** 临时账号只用于明确的登录边界，生产初始化仍只使用已确认清单。 */
  protected long fixture(String username, String phone, String roleCode, String password) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              UserEntity user =
                  new UserEntity(
                      username,
                      encoder.encode(password),
                      "T05测试人员",
                      departments.findById(rootId).orElseThrow(),
                      true);
              user.updateProfile(phone, "测试岗位");
              if (roleCode != null) {
                user.assignRole(
                    roles.findAll().stream()
                        .filter(role -> role.getCode().equals(roleCode))
                        .findFirst()
                        .orElseThrow());
              }
              return users.save(user).getId();
            });
  }

  /** 测试角色只关联指定的现有权限，用于验证日志范围独立于完整K。 */
  protected long createRole(String code, String permissionCode) {
    return new TransactionTemplate(transactions)
        .execute(
            status -> {
              RoleEntity role = roles.save(new RoleEntity(code, "测试角色"));
              long permissionId =
                  jdbc.queryForObject(
                      "SELECT id FROM permissions WHERE code=?", Long.class, permissionCode);
              jdbc.update(
                  "INSERT INTO role_permissions(role_id,permission_id) VALUES(?,?)",
                  role.getId(),
                  permissionId);
              fixtureData().rolePermissions(role.getId());
              return role.getId();
            });
  }

  /** 明确清理临时账号的日志引用和关联，不关闭外键或动原始人员。 */
  protected void removeFixture(long userId) {
    jdbc.update("DELETE FROM authorization_logs WHERE user_id=?", userId);
    jdbc.update("DELETE FROM user_roles WHERE user_id=?", userId);
    jdbc.update("DELETE FROM users WHERE id=?", userId);
  }

  /** 临时角色清理不修改五个初始角色。 */
  protected void removeRole(long roleId) {
    jdbc.update("DELETE FROM user_roles WHERE role_id=?", roleId);
    jdbc.update("DELETE FROM role_permissions WHERE role_id=?", roleId);
    jdbc.update("DELETE FROM roles WHERE id=?", roleId);
  }

  @Autowired
  private PopulationInitialization population;

  /** 全量数据库夹具的就绪状态随当前测试上下文销毁。 */
  static final class PopulationInitialization {
    private boolean ready;
  }

}
