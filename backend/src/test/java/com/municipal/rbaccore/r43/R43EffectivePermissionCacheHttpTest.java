package com.municipal.rbaccore.r43;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** R33：Redis 缓存本人有效权限时保持请求级准入、作用域隔离与提交后失效。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.cache.enabled=true",
      "app.cache.ttl-seconds=2",
      "spring.data.redis.host=${RBAC_CACHE_REDIS_HOST:127.0.0.1}",
      "spring.data.redis.port=${RBAC_CACHE_REDIS_PORT:6380}"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R43EffectivePermissionCacheHttpTest extends PersonnelManagementHttpFixture {
  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String SELF = "/api/me";
  private static final String ROLE_PATCH = "/api/roles/%s";
  private static final String REDIS_HOST =
      System.getenv().getOrDefault("RBAC_CACHE_REDIS_HOST", "127.0.0.1");
  private static final int REDIS_PORT =
      Integer.parseInt(System.getenv().getOrDefault("RBAC_CACHE_REDIS_PORT", "6380"));

  /** 每个用例从空缓存开始，避免上一用例的同号人员结果串场。 */
  @BeforeEach
  void resetCache() {
    assumeTrue(redisAvailable(), "本机隔离 Redis 未启动");
    flushRedis();
  }

  /** 用例结束后清理本机隔离实例，不触碰其他数据。 */
  @AfterEach
  void clearCache() {
    if (redisAvailable()) {
      flushRedis();
    }
  }

  /** 命中缓存时不回表；写事务提交后下一请求按新角色权限重算。 */
  @Test
  @DisplayName("TC-R43 缓存命中跳过重算，HTTP 写提交后失效")
  void R43_CacheHitSkipsRecomputeAndWriteInvalidates() throws Exception {
    long source =
        role("t11-cache-source", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    // 绕过 HTTP 直接删除映射，模拟缓存命中期间数据库已被其他实例更新。
    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        source,
        permissionIds.get("rbac.users.read"));
    JsonNode cached = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    assertNotNull(find(cached, "rbac.users.read"), "TTL 内应继续返回缓存的有效权限");

    // 任一成功写请求在事务提交后推进版本，下一请求必须按当前状态重算。
    success(
        request(
            "PATCH",
            ROLE_PATCH.formatted(source),
            token(ROOT),
            Map.of("name", "t11-cache-source-renamed")),
        200);
    JsonNode refreshed = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    assertNull(find(refreshed, "rbac.users.read"));
  }

  /** 不同人员使用独立键，缓存一个账号不泄漏或覆盖另一个账号的结果。 */
  @Test
  @DisplayName("TC-R43 人员维度缓存隔离")
  void R43_CacheIsolatesUsers() throws Exception {
    long source =
        role("t11-cache-isolation", List.of(permissionIds.get("rbac.resources.read")), true);
    assign(employeeUserId, source);
    String employee = token(EMPLOYEE);
    String departmentManager = token(DEPT);
    assertNotNull(
        find(success(request("GET", SELF_PERMISSIONS, employee, null), 200),
            "rbac.resources.read"));

    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        source,
        permissionIds.get("rbac.resources.read"));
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
  @DisplayName("TC-R43 缓存按 TTL 过期")
  void R43_CacheExpiresAfterTtl() throws Exception {
    long source =
        role("t11-cache-ttl", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        source,
        permissionIds.get("rbac.users.read"));
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    Thread.sleep(2600);
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
  }

  /** 本人身份的部门名称命中缓存，写请求提交后按新事实重算。 */
  @Test
  @DisplayName("TC-R43 本人身份缓存命中与写后失效")
  void R43_IdentityCacheHitAndWriteInvalidates() throws Exception {
    String jwt = token(DEPT);
    JsonNode first = success(request("GET", SELF, jwt, null), 200);
    assertEquals("工程部", first.path("user").path("departmentName").asText());

    jdbc.update("UPDATE departments SET name='工程部-直改' WHERE id=?", childId);
    JsonNode cached = success(request("GET", SELF, jwt, null), 200);
    assertEquals("工程部", cached.path("user").path("departmentName").asText());

    success(
        request(
            "PATCH",
            ROLE_PATCH.formatted(personnelRoleId),
            token(ROOT),
            Map.of("name", "t11-personnel-renamed")),
        200);
    JsonNode refreshed = success(request("GET", SELF, jwt, null), 200);
    assertEquals("工程部-直改", refreshed.path("user").path("departmentName").asText());
  }

  /** 其他实例成功写后推进共享版本，本实例下一请求即按数据库当前状态重算。 */
  @Test
  @DisplayName("TC-R43 实例间共享版本失效")
  void R43_SharedVersionInvalidatesAcrossInstances() throws Exception {
    long source =
        role("t11-cache-shared", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        source,
        permissionIds.get("rbac.users.read"));
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));

    // 直接推进 Redis 共享版本，等价于另一个实例完成写事务后的失效动作。
    redisCommand("INCR rbac:cache:version");
    assertNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
  }

  /** 角色继承关系写入提交后，下一请求按新的父链重算有效权限。 */
  @Test
  @DisplayName("TC-R43 角色继承变更后下一请求生效")
  void R43_RoleInheritanceChangeInvalidatesNextRequest() throws Exception {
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
            "/api/roles/%s/parents".formatted(child),
            token(ROOT),
            Map.of("ids", List.of(parent))),
        200);
    assertNotNull(
        find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
  }

  /** 并发读取共享同一快照，不因线程竞争把旧数据库值写回新版本。 */
  @Test
  @DisplayName("TC-R43 并发读共享缓存快照")
  void R43_ConcurrentReadsShareCachedSnapshot() throws Exception {
    long source =
        role("t11-cache-concurrent", List.of(permissionIds.get("rbac.users.read")), true);
    assign(employeeUserId, source);
    String jwt = token(EMPLOYEE);
    assertNotNull(find(success(request("GET", SELF_PERMISSIONS, jwt, null), 200), "rbac.users.read"));
    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
        source,
        permissionIds.get("rbac.users.read"));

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

  /** 本机隔离 Redis 是否可连接；不可连接时跳过缓存行为用例。 */
  private static boolean redisAvailable() {
    try (Socket socket = new Socket()) {
      socket.connect(new InetSocketAddress(REDIS_HOST, REDIS_PORT), 500);
      return true;
    } catch (IOException exception) {
      return false;
    }
  }

  /** 直接发送 Redis 内联命令清理专用实例，避免依赖额外客户端。 */
  private static void flushRedis() {
    redisCommand("FLUSHDB");
  }

  /** 发送一条 Redis 内联命令并读取状态行，用于模拟跨实例版本推进。 */
  private static void redisCommand(String command) {
    try (Socket socket = new Socket(REDIS_HOST, REDIS_PORT)) {
      socket.setSoTimeout(2000);
      OutputStream output = socket.getOutputStream();
      output.write((command + "\r\n").getBytes(StandardCharsets.US_ASCII));
      output.flush();
      socket.getInputStream().read();
    } catch (IOException exception) {
      throw new AssertionError("执行本机隔离 Redis 命令失败", exception);
    }
  }
}
