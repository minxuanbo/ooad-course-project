package com.municipal.rbaccore.r49;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RedisCacheTestFixture;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import com.municipal.rbaccore.service.port.cache.AuthorizationVersion;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Import;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** R49 ：Redis 缓存本人有效权限时保持请求级准入、作用域隔离与提交后失效。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.cache.enabled=true",
      "app.cache.ttl-seconds=2"
    })
@ActiveProfiles("core-user-test")
@Import({PersonnelManagementHttpFixture.LockFixtures.class, RedisCacheTestFixture.Loopback.class})
class R49EffectivePermissionCacheHttpTest extends PersonnelManagementHttpFixture {
  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String SELF = "/api/me";
  private static final String ROLE_PERMISSIONS = "/api/roles/%s/permissions";
  private static final String CONSTRAINTS = "/api/role-constraints";
  private static final String ROLE_PARENTS = "/api/roles/%s/parents";

  @Autowired
  private MeterRegistry meters;

  @Autowired
  private AuthorizationVersion versions;

  @Autowired
  private LettuceConnectionFactory redis;

  @Autowired
  private Environment environment;

  @Autowired
  private CacheManager caches;

  /** 每个 Spring 上下文独享 Redis 键前缀。 */
  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    RedisCacheTestFixture.register(registry);
  }

  /** 每个用例从空缓存开始，避免上一用例的同号人员结果串场。 */
  @BeforeEach
  void resetCache() {
    RedisCacheTestFixture.requireAvailable();
    RedisCacheTestFixture.clear(caches);
  }

  /** 命中缓存时不回表；写事务提交后下一请求按新角色权限重算。 */
  @Test
  @DisplayName("TC-R49 缓存命中跳过重算，HTTP 写提交后失效")
  void R49_CacheHitSkipsRecomputeAndWriteInvalidates() throws Exception {
    long source =
        role("t11-cache-source", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    double hits = counter("hit");
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    assertEquals(hits + 1, counter("hit"));

    revoke(source);
    JsonNode refreshed = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    assertNull(find(refreshed, "rbac.users.read"));
  }

  /** 不同人员使用独立键，缓存一个账号不泄漏或覆盖另一个账号的结果。 */
  @Test
  @DisplayName("TC-R49 人员维度缓存隔离")
  void R49_CacheIsolatesUsers() throws Exception {
    long source =
        role("t11-cache-isolation", List.of(permissionIds.get("rbac.resources.read")), true);
    assign(employeeUserId, source);
    String employee = token(EMPLOYEE);
    String departmentManager = token(DEPT);
    assertNotNull(
        find(success(request("GET", SELF_PERMISSIONS, employee, null), 200),
            "rbac.resources.read"));

    // 部门管理者没有该角色来源，缓存键隔离时不得复用人员的快照。
    assertNull(
        find(
            success(request("GET", SELF_PERMISSIONS, departmentManager, null), 200),
            "rbac.resources.read"));
  }

  /** 超过 TTL 后旧快照自然过期，下一请求返回数据库当前状态。 */
  @Test
  @DisplayName("TC-R49 缓存按 TTL 过期")
  void R49_CacheExpiresAfterTtl() throws Exception {
    long source =
        role("t11-cache-ttl", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    double misses = counter("miss");
    Thread.sleep(2600);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    assertEquals(misses + 1, counter("miss"));
  }

  /** 部门名称和版本一并提交，Redis 中旧身份不再命中。 */
  @Test
  @DisplayName("TC-R49 本人身份随部门写入更新")
  void R49_IdentityCacheHitAndWriteInvalidates() throws Exception {
    String jwt = token(DEPT);
    JsonNode first = success(request("GET", SELF, jwt, null), 200);
    assertEquals("工程部", first.path("user").path("departmentName").asText());
    jdbc.update("UPDATE departments SET name='工程部-更新' WHERE id=?", childId);
    JsonNode refreshed = success(request("GET", SELF, jwt, null), 200);
    assertEquals("工程部-更新", refreshed.path("user").path("departmentName").asText());
  }

  /** 缓存连接暂停期间提交撤权，恢复原 Redis 后不能复用已预热的权限。 */
  @Test
  @DisplayName("TC-R49 Redis 恢复后不复用已撤销的缓存")
  void R49_RedisRecoveryKeepsRevocation() throws Exception {
    long source = role("t11-cache-recovery", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    redis.stop();
    try {
      revoke(source);
      assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    } finally {
      redis.start();
    }
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
  }

  /** 另一事务提交撤权后，旧读事务仍只能观察到旧授权版本。 */
  @Test
  @DisplayName("TC-R49 并发撤权与读事务使用同一 MySQL 快照")
  void R49_ReadSnapshotKeepsItsAuthorizationVersion() throws Exception {
    long source = role("t11-cache-snapshot", List.of(permissionIds.get("rbac.users.read")), true);
    long permission = permissionIds.get("rbac.users.read");
    assign(employeeUserId, source);
    ExecutorService writer = Executors.newSingleThreadExecutor();
    TransactionTemplate read = new TransactionTemplate(transactions);
    read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    String oldVersion;
    try {
      oldVersion = read.execute(status -> {
        assertEquals(1, rolePermissionCount(source, permission));
        String version = versions.current();
        try {
          writer.submit(() -> {
            revoke(source);
            return null;
          }).get(10, TimeUnit.SECONDS);
        } catch (Exception exception) {
          throw new AssertionError("另一授权事务未完成", exception);
        }
        assertEquals(1, rolePermissionCount(source, permission));
        assertEquals(version, versions.current());
        return version;
      });
    } finally {
      writer.shutdownNow();
    }
    assertNotEquals(oldVersion, versions.current());
    assertEquals(0, rolePermissionCount(source, permission));
  }

  /** 两个真正运行的应用实例共享数据库和 Redis，写入端不需要通知读取端。 */
  @Test
  @DisplayName("TC-R49 第二应用实例提交后第一实例立即丢弃旧授权")
  void R49_SharedVersionInvalidatesAcrossInstances() throws Exception {
    long source = role("t11-cache-shared", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    try (ConfigurableApplicationContext second = new SpringApplicationBuilder(RuntimeConfiguration.class, RedisCacheTestFixture.Loopback.class)
        .profiles("core-user-test")
        .run("--spring.config.name=application-core-user-test", "--spring.sql.init.mode=never",
            "--server.address=127.0.0.1", "--server.port=0", "--app.cache.enabled=true",
            "--app.cache.namespace=" + environment.getRequiredProperty("app.cache.namespace"),
            "--r49.redis.port=" + environment.getRequiredProperty("r49.redis.port"))) {
      int port = ((ServletWebServerApplicationContext) second).getWebServer().getPort();
      HttpHeaders headers = new HttpHeaders();
      headers.setBearerAuth(second.getBean(IdentityTokenStore.class).beginLogin().issue(rootUserId, "rbac"));
      success(new TestRestTemplate().exchange(
          "http://127.0.0.1:" + port + ROLE_PERMISSIONS.formatted(source),
          HttpMethod.PUT, new HttpEntity<>(Map.of("ids", List.of(permissionIds.get("rbac.login"))), headers), String.class), 200);
    }
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
  }

  /** 用已有缓存身份验证 RBAC2 拒绝回滚，以及解除规则后的合法授予。 */
  @Test
  @DisplayName("TC-R49 暖缓存中的 RBAC2 拒绝与合法重试")
  void R49_WarmCacheHonorsRbac2Rollback() throws Exception {
    long first = role("t11-cache-rule-first",
        List.of(permissionIds.get("rbac.login"), permissionIds.get("rbac.users.read")), true);
    long second = role("t11-cache-rule-second",
        List.of(permissionIds.get("rbac.resources.read")), true);
    assign(employeeUserId, first);
    String admin = token(ROOT);
    String jwt = token(EMPLOYEE);
    long rule = success(request("POST", CONSTRAINTS, admin, Map.of(
        "name", "缓存回归互斥角色", "relation", "USER_ROLE", "type", "MUTEX",
        "memberIds", List.of(first, second))), 201).path("id").asLong();
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.resources.read"));
    String prior = versions.current();
    String target = userRoles(employeeUserId);
    assertError(request("PUT", target, admin, Map.of("ids", List.of(first, second))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(prior, versions.current());
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.resources.read"));

    assertEquals(204, request("DELETE", CONSTRAINTS + "/" + rule, admin, null).getStatusCode().value());
    success(request("PUT", target, admin, Map.of("ids", List.of(first, second))), 200);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.resources.read"));
  }

  /** 通过真正的角色权限写入 API 撤销授权。 */
  private void revoke(long role) throws Exception {
    success(request("PUT", ROLE_PERMISSIONS.formatted(role), token(ROOT),
        Map.of("ids", List.of(permissionIds.get("rbac.login")))), 200);
  }

  /** 读取当前事务可见的角色权限关系。 */
  private int rolePermissionCount(long role, long permission) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM role_permissions WHERE role_id=? AND permission_id=?",
        Integer.class, role, permission);
  }

  /** 用真实 Redis 的命中和未命中计数检查缓存行为。 */
  private double counter(String result) {
    return meters.counter("rbac.cache.requests", "cache", CacheNames.PERMISSIONS, "result", result).count();
  }

  /** 角色继承关系写入提交后，下一请求按新的父链重算有效权限。 */
  @Test
  @DisplayName("TC-R49 角色继承变更后下一请求生效")
  void R49_RoleInheritanceChangeInvalidatesNextRequest() throws Exception {
    long child =
        role("t11-cache-child", List.of(permissionIds.get("rbac.login")), true);
    long parent =
        role("t11-cache-parent", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, child);
    String jwt = token(EMPLOYEE);
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    success(
        request(
            "PUT",
            ROLE_PARENTS.formatted(child),
            token(ROOT),
            Map.of("ids", List.of(parent))),
        200);
    assertNotNull(
        find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
  }

  /** 并发读取共享同一快照，不因线程竞争把旧数据库值写回新版本。 */
  @Test
  @DisplayName("TC-R49 并发读共享缓存快照")
  void R49_ConcurrentReadsShareCachedSnapshot() throws Exception {
    long source =
        role("t11-cache-concurrent", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    int workers = 8;
    ExecutorService pool = Executors.newFixedThreadPool(workers);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    try {
      for (int index = 0; index < workers; index++) {
        results.add(
            pool.submit(
                () -> {
                  start.await(5, TimeUnit.SECONDS);
                  JsonNode body =
                      success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
                  return find(body, "rbac.users.read") != null;
                }));
      }
      start.countDown();
      for (Future<Boolean> result : results) {
        assertTrue(result.get(15, TimeUnit.SECONDS), "同版本并发读应命中同一快照");
      }
    } finally {
      pool.shutdownNow();
    }
  }

  /** 为夹具员工增加角色来源，模拟已存在的授权事实。 */
  private void assign(long userId, long roleId) {
    jdbc.update("INSERT INTO user_roles(user_id,role_id) VALUES(?,?)", userId, roleId);
    fixtureData().userRoles(userId);
  }

  /** 按稳定编码定位有效权限项。 */
  private JsonNode find(JsonNode body, String code) {
    for (JsonNode item : body.path("permissions")) {
      if (code.equals(item.path("code").asText())) {
        return item;
      }
    }
    return null;
  }
}
