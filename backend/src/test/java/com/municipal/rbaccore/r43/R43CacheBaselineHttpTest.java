package com.municipal.rbaccore.r43;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** R33：用同一数据与请求量比较冷、暖缓存的命中率、延迟和数据库负载。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF",
      "app.cache.enabled=true",
      "app.cache.ttl-seconds=120",
      "spring.data.redis.host=${RBAC_CACHE_REDIS_HOST:127.0.0.1}",
      "spring.data.redis.port=${RBAC_CACHE_REDIS_PORT:6380}"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R43CacheBaselineHttpTest extends PersonnelManagementHttpFixture {
  private static final int REQUESTS = 30;
  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String SELF = "/api/me";
  private static final String REDIS_HOST =
      System.getenv().getOrDefault("RBAC_CACHE_REDIS_HOST", "127.0.0.1");
  private static final int REDIS_PORT =
      Integer.parseInt(System.getenv().getOrDefault("RBAC_CACHE_REDIS_PORT", "6380"));

  @Autowired
  private EntityManagerFactory entityManagerFactory;

  @Autowired
  private MeterRegistry meters;

  /** 每次从空缓存开始，冷相位逐请求清空以模拟持续未命中。 */
  @BeforeEach
  void resetCache() {
    assumeTrue(redisAvailable(), "本机隔离 Redis 未启动");
    redisCommand("FLUSHDB");
  }

  /** 同一数据库和数据量下记录两类高频读的冷、暖相位基线。 */
  @Test
  @DisplayName("TC-R43 冷暖缓存命中率、延迟与数据库负载基线")
  void R43_RecordColdAndWarmBaseline() throws Exception {
    String jwt = token(DEPT);
    assertNotNull(
        success(request("GET", SELF_PERMISSIONS, jwt, null), 200).path("permissions"));
    assertNotNull(success(request("GET", SELF, jwt, null), 200).path("user"));

    List<Map<String, Object>> rows = new ArrayList<>();
    rows.add(measure(jwt, "rbac-permissions", SELF_PERMISSIONS, true));
    rows.add(measure(jwt, "rbac-permissions", SELF_PERMISSIONS, false));
    rows.add(measure(jwt, "rbac-identity", SELF, true));
    rows.add(measure(jwt, "rbac-identity", SELF, false));

    Map<String, Object> baseline = new LinkedHashMap<>();
    baseline.put("requests", REQUESTS);
    baseline.put("phases", rows);
    Path output = Path.of("target", "cache-baseline.json");
    Files.createDirectories(output.getParent());
    new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(output.toFile(), baseline);
    rows.forEach(row -> System.out.println("CACHE_BASELINE " + row));

    for (Map<String, Object> cold : rows.stream().filter(row -> "cold".equals(row.get("phase"))).toList()) {
      Map<String, Object> warm =
          rows.stream()
              .filter(row -> row.get("endpoint").equals(cold.get("endpoint")))
              .filter(row -> "warm".equals(row.get("phase")))
              .findFirst()
              .orElseThrow();
      assertTrue(((Double) warm.get("hitRate")) >= 0.95, "暖相位命中率应接近 100%");
      assertEquals(0.0, (Double) cold.get("hitRate"), 0.001, "冷相位不得命中");
      assertTrue(
          ((Double) warm.get("queriesPerRequest")) < ((Double) cold.get("queriesPerRequest")),
          "暖相位数据库负载应低于冷相位");
    }
  }

  /** 按冷或暖相位执行固定请求量，返回命中率、耗时与每请求查询数。 */
  private Map<String, Object> measure(String jwt, String cache, String path, boolean cold)
      throws Exception {
    String phase = cold ? "cold" : "warm";
    double hitsBefore = counter(cache, "hit");
    double missesBefore = counter(cache, "miss");
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

    if (!cold) {
      success(request("GET", path, jwt, null), 200);
    }
    statistics.clear();
    long queries = 0;
    List<Long> nanos = new ArrayList<>();
    for (int index = 0; index < REQUESTS; index++) {
      if (cold) {
        redisCommand("FLUSHDB");
      }
      long started = System.nanoTime();
      success(request("GET", path, jwt, null), 200);
      nanos.add(System.nanoTime() - started);
    }
    queries = statistics.getPrepareStatementCount();
    double hits = counter(cache, "hit") - hitsBefore;
    double misses = counter(cache, "miss") - missesBefore;

    Collections.sort(nanos);
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("endpoint", path);
    row.put("phase", phase);
    row.put("requests", REQUESTS);
    row.put("hits", hits);
    row.put("misses", misses);
    row.put("hitRate", hits / (hits + misses));
    row.put("queries", queries);
    row.put("queriesPerRequest", queries / (double) REQUESTS);
    row.put("meanMs", round(nanos.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6));
    row.put("p50Ms", round(percentile(nanos, 0.50) / 1e6));
    row.put("p95Ms", round(percentile(nanos, 0.95) / 1e6));
    return row;
  }

  /** 读取指定缓存命名空间和结果的累计计数，未产生过事件时返回 0。 */
  private double counter(String cache, String result) {
    Search search = meters.find("rbac.cache.requests").tag("cache", cache).tag("result", result);
    return search.counter() == null ? 0 : search.counter().count();
  }

  /** 取升序数组的最近秩分位数。 */
  private static long percentile(List<Long> sorted, double ratio) {
    int index = (int) Math.min(sorted.size() - 1L, Math.round(ratio * (sorted.size() - 1)));
    return sorted.get(index);
  }

  /** 统一保留三位小数，方便记录和比较。 */
  private static double round(double value) {
    return Math.round(value * 1000.0) / 1000.0;
  }

  /** 本机隔离 Redis 是否可连接；不可连接时跳过基线用例。 */
  private static boolean redisAvailable() {
    try (Socket socket = new Socket()) {
      socket.connect(new InetSocketAddress(REDIS_HOST, REDIS_PORT), 500);
      return true;
    } catch (IOException exception) {
      return false;
    }
  }

  /** 直接发送 Redis 内联命令，避免为非功能验证引入额外客户端依赖。 */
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
