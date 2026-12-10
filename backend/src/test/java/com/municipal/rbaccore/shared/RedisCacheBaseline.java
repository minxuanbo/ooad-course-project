package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.springframework.cache.CacheManager;

/** R43 各 HTTP 入口按相同口径记录冷暖数据。 */
public final class RedisCacheBaseline {
  private static final int REQUESTS = 30;
  private final CacheManager caches;
  private final MeterRegistry meters;
  private final Statistics statistics;
  private final List<Map<String, Object>> phases = new ArrayList<>();

  /** 统计绑定当前测试上下文，缓存仅清理其独立前缀。 */
  public RedisCacheBaseline(CacheManager caches, MeterRegistry meters, EntityManagerFactory emf) {
    this.caches = caches;
    this.meters = meters;
    this.statistics = emf.unwrap(SessionFactory.class).getStatistics();
  }

  /** 使用相同账号与请求数量分别运行冷、暖两相位。 */
  public void sample(String path, String cache, Callable<?> request, boolean requireSqlReduction)
      throws Exception {
    Map<String, Object> cold = measure(path, cache, request, true);
    Map<String, Object> warm = measure(path, cache, request, false);
    assertEquals(0.0, (Double) cold.get("hitRate"));
    assertTrue((Double) warm.get("hitRate") >= 0.95);
    if (requireSqlReduction) {
      assertTrue((Long) warm.get("queries") < (Long) cold.get("queries"));
    }
    phases.add(cold);
    phases.add(warm);
  }

  /** 写出到测试构建目录，便于核对原始数据。 */
  public void write(String filename) throws Exception {
    Path output = Path.of("target", filename);
    Files.createDirectories(output.getParent());
    new ObjectMapper().writerWithDefaultPrettyPrinter()
        .writeValue(output.toFile(), Map.of("requests", REQUESTS, "phases", phases));
    for (Map<String, Object> phase : phases) {
      System.out.println("CACHE_BASELINE " + phase);
    }
  }

  /** 先完成暖相位预热，再同时开始计数、计时和统计 SQL。 */
  private Map<String, Object> measure(String path, String cache, Callable<?> request, boolean cold)
      throws Exception {
    if (!cold) {
      request.call();
    }
    double hitsBefore = counter(cache, "hit");
    double missesBefore = counter(cache, "miss");
    double errorsBefore = counter(cache, "error");
    statistics.clear();
    List<Long> nanos = new ArrayList<>(REQUESTS);
    for (int index = 0; index < REQUESTS; index++) {
      if (cold) {
        caches.getCache(cache).clear();
      }
      long started = System.nanoTime();
      request.call();
      nanos.add(System.nanoTime() - started);
    }
    long queries = statistics.getPrepareStatementCount();
    double hits = counter(cache, "hit") - hitsBefore;
    double misses = counter(cache, "miss") - missesBefore;
    double errors = counter(cache, "error") - errorsBefore;
    assertEquals(REQUESTS, hits + misses + errors, "每个业务请求只计一次缓存读取");
    assertEquals(0.0, errors, "基线阶段 Redis 不应产生错误");

    nanos.sort(Long::compareTo);
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("endpoint", path);
    row.put("phase", cold ? "cold" : "warm");
    row.put("requests", REQUESTS);
    row.put("hitRate", hits / REQUESTS);
    row.put("queries", queries);
    row.put("queriesPerRequest", queries / (double) REQUESTS);
    row.put("meanMs", round(nanos.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6));
    row.put("p50Ms", round(nanos.get((REQUESTS + 1) / 2 - 1) / 1e6));
    row.put("p95Ms", round(nanos.get((int) Math.ceil(REQUESTS * 0.95) - 1) / 1e6));
    return row;
  }

  /** 读取指定缓存与结果的累计事件数。 */
  private double counter(String cache, String result) {
    Search search = meters.find("rbac.cache.requests").tag("cache", cache).tag("result", result);
    return search.counter() == null ? 0 : search.counter().count();
  }

  /** 统一耗时的小数位数。 */
  private static double round(double value) {
    return Math.round(value * 1000.0) / 1000.0;
  }
}
