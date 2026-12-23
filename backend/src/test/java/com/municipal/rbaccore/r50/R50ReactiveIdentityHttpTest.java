package com.municipal.rbaccore.r50;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.auth.ReactiveIdentityUseCase;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import com.municipal.rbaccore.shared.RedisCacheTestFixture;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.Objects;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import reactor.core.Disposable;

/** 使用真实HTTP及隔离库验证满血版两条身份入口的实际请求链。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.cache.enabled=true"
    })
@ActiveProfiles("core-resource-test")
@Import(RedisCacheTestFixture.Loopback.class)
@EnabledIfEnvironmentVariable(named = "APP_BACKEND_STRATEGY", matches = "fullpower")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class R50ReactiveIdentityHttpTest extends ExternalIdentityContractFixture {
  /** 旧数据中角色的归属节点仍参与投影判定。 */
  @Test
  @DisplayName("TC-R50 响应式外部身份识别直属部门的历史角色")
  void R50_readsDepartmentRoleOwner() {
    jdbc.update("UPDATE roles SET role_type='DEPARTMENT_CUSTOM',owner_department_id=1 WHERE id=2");
    fixtureData().rolePermissions(2);
    String course = courseLogin();
    assertEquals("2", request(ME, HttpMethod.GET, course, null, 200).path("subject").asText());
  }
  @Autowired
  private MeterRegistry meters;

  @Autowired
  private EntityManagerFactory entityFactory;

  @Autowired
  private ReactiveIdentityUseCase reactiveIdentity;

  /** 缓存只在本次一次性回环 Redis 命名空间读取与写入。 */
  @DynamicPropertySource
  static void localRedis(DynamicPropertyRegistry registry) {
    RedisCacheTestFixture.register(registry);
  }

  /** 已有登录产生的会话访问同端口的响应式入口，跨受众访问仍然拒绝。 */
  @Test
  @DisplayName("TC-R50 满血版真实HTTP走WebFlux并保持两类身份契约")
  void R50_RoutesManagementAndExternalMeThroughWebFlux() {
    String admin = adminLogin();
    String course = courseLogin();
    double beforeManagement = reactiveRequests(RBAC_ME);
    double beforeExternal = reactiveRequests(ME);
    Statistics sql = entityFactory.unwrap(SessionFactory.class).getStatistics();
    boolean previous = sql.isStatisticsEnabled();
    sql.setStatisticsEnabled(true);
    long beforeJdbc = sql.getPrepareStatementCount();
    try {
      JsonNode management = request(RBAC_ME, HttpMethod.GET, admin, null, 200);
      assertEquals("r32-admin", management.path("data").path("user").path("username").asText());
      JsonNode external = request(ME, HttpMethod.GET, course, null, 200);
      assertEquals("2", external.path("subject").asText());
      request(ME, HttpMethod.GET, admin, null, 401);
      request(RBAC_ME, HttpMethod.GET, course, null, 401);
      assertEquals(beforeJdbc, sql.getPrepareStatementCount(), "响应式身份处理不执行 Hibernate SQL");
    } finally {
      sql.setStatisticsEnabled(previous);
    }

    assertEquals(2, reactiveRequests(RBAC_ME) - beforeManagement);
    assertEquals(2, reactiveRequests(ME) - beforeExternal);
    assertTrue(Objects.requireNonNull(meters.find("rbac.fullpower.reactive.connections")
        .tag("state", "allocated").gauge()).value() > 0);
  }

  /** 命中使用现有加密缓存，提交撤权后的下一次请求按当前域事实拒绝。 */
  @Test
  @DisplayName("TC-R50 暖缓存不能继续使用已撤销的应用登录资格")
  void R50_RevocationInvalidatesWarmExternalIdentity() {
    RedisCacheTestFixture.requireAvailable();
    jdbc.update("INSERT INTO application_profiles(system_id,login_permission_code) VALUES(2,'LOGIN')");
    String course = courseLogin();
    double before = cacheHits(CacheNames.APPLICATION_IDENTITY);
    request(ME, HttpMethod.GET, course, null, 200);
    request(ME, HttpMethod.GET, course, null, 200);
    assertEquals(1, cacheHits(CacheNames.APPLICATION_IDENTITY) - before);
    jdbc.update("UPDATE permissions SET enabled=0 WHERE system_id=2 AND code='LOGIN'");
    assertEquals("APPLICATION_ACCESS_DENIED",
        request(ME, HttpMethod.GET, course, null, 403).path("code").asText());
  }

  /** 动态来源由响应式目录读取，应用停用后同一来源不再获准。 */
  @Test
  @DisplayName("TC-R50 已登记来源可跨域读取响应式身份，未登记来源拒绝")
  void R50_AppliesDynamicCorsToReactiveMe() {
    String base = "http://127.0.0.1:5169";
    jdbc.update("INSERT INTO application_profiles(system_id,entry_url) VALUES(2,?)", base + "/portal");
    String course = courseLogin();
    assertEquals(base, withOrigin(course, base).getHeaders().getAccessControlAllowOrigin());
    assertEquals(403, withOrigin(course, "http://127.0.0.1:5170").getStatusCode().value());
  }

  /** 分页仍由既有入口执行，边界不因同进程新增 WebFlux 而改变。 */
  @Test
  @DisplayName("TC-R50 外部目录在原 MVC 链保持分页端点及输入边界")
  void R50_KeepsDirectoryOnMvc() {
    String admin = courseLogin();
    jdbc.update("INSERT IGNORE INTO role_permissions VALUES(2,108)");
    fixtureData().rolePermissions(2);
    request(DIRECTORY + "?page=0&pageSize=0", HttpMethod.GET, admin, null, 400);
  }

  /** 独立连接持有表锁时身份读取按 HTTP 截止时间取消，随后恢复正常。 */
  @Test
  @DisplayName("TC-R50 真实 MySQL 等待超时返回稳定错误，解除后连接可继续使用")
  void R50_TimesOutWaitingForMysqlAndReleasesConnection() throws Exception {
    String admin = adminLogin();
    double before = timeoutCount();
    try (Connection blocker = Objects.requireNonNull(jdbc.getDataSource()).getConnection();
         Statement lock = blocker.createStatement()) {
      lock.execute("LOCK TABLES users WRITE");
      try {
        long start = System.nanoTime();
        JsonNode error = request(RBAC_ME, HttpMethod.GET, admin, null, 500);
        assertEquals("INTERNAL_ERROR", error.path("code").asText());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).compareTo(Duration.ofSeconds(12)) < 0);
        assertEquals(1, timeoutCount() - before);
      } finally {
        lock.execute("UNLOCK TABLES");
      }
    }
    awaitAcquired(0);
    request(RBAC_ME, HttpMethod.GET, admin, null, 200);
  }

  /** 主动取消同一用例的订阅，即使没有 HTTP 截止时间也归还连接。 */
  @Test
  @DisplayName("TC-R50 客户端取消订阅后不用等待 HTTP 超时即可清理事务")
  void R50_CancelledSubscriptionReleasesConnection() throws Exception {
    String admin = adminLogin();
    double cancellations = transactionCancellations();
    try (Connection blocker = Objects.requireNonNull(jdbc.getDataSource()).getConnection();
         Statement lock = blocker.createStatement()) {
      lock.execute("LOCK TABLES users WRITE");
      Disposable pending = reactiveIdentity.management("Bearer " + admin, new IgnoredIdentity())
          .subscribe(value -> {}, error -> {});
      try {
        awaitAcquired(1);
        pending.dispose();
        assertEquals(1, transactionCancellations() - cancellations);
      } finally {
        pending.dispose();
        lock.execute("UNLOCK TABLES");
      }
    }
    awaitAcquired(0);
    request(RBAC_ME, HttpMethod.GET, admin, null, 200);
  }

  /** 直接调用同一应用用例，不采集 HTTP 审计身份。 */
  private static final class IgnoredIdentity implements ReactiveIdentityUseCase.RequestIdentity {
    /** 此测试只观察事务资源。 */
    @Override
    public void actor(Long id, String username) {}

    /** 此测试没有外部应用上下文。 */
    @Override
    public void application(String code) {}
  }

  /** 有界等待当前连接池达到测试所需的借出数量。 */
  private void awaitAcquired(int expected) throws InterruptedException {
    long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
    while (acquiredConnections() != expected && System.nanoTime() < deadline) {
      Thread.sleep(20);
    }
    assertEquals(expected, acquiredConnections(), "R2DBC 已借出连接数");
  }

  /** 取消信号必须在解除测试锁前到达 R2DBC 事务边界。 */
  private double transactionCancellations() {
    Counter counter = meters.find("rbac.fullpower.reactive.transaction.cancellations").counter();
    return counter == null ? 0 : counter.count();
  }

  /** 量测当前测试进程已借出的 R2DBC 连接数。 */
  private double acquiredConnections() {
    return Objects.requireNonNull(meters.find("rbac.fullpower.reactive.connections")
        .tag("state", "acquired").gauge()).value();
  }

  /** 带指定来源访问，允许读取纯文本 CORS 错误和 JSON 成功。 */
  private ResponseEntity<String> withOrigin(String token, String origin) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    headers.setOrigin(origin);
    return http.exchange(ME, HttpMethod.GET, new HttpEntity<>(headers), String.class);
  }

  /** 计数器只在真实 WebFlux 路由收到请求时增长。 */
  private double reactiveRequests(String path) {
    return count("rbac.fullpower.reactive.requests", "path", path);
  }

  /** 允许读取尚未产生的异常计数器。 */
  private double timeoutCount() {
    return count("rbac.fullpower.reactive.timeouts", "path", RBAC_ME);
  }

  /** 读取既有缓存命中统计。 */
  private double cacheHits(String namespace) {
    Counter counter = meters.find("rbac.cache.requests").tags("cache", namespace, "result", "hit").counter();
    return counter == null ? 0 : counter.count();
  }

  /** 选路断言只检查本次测试的增量。 */
  private double count(String name, String key, String value) {
    Counter counter = meters.find(name).tag(key, value).counter();
    return counter == null ? 0 : counter.count();
  }
}
