package com.municipal.rbaccore.r49;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.shared.RedisCacheBaseline;
import com.municipal.rbaccore.shared.RedisCacheTestFixture;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** R49 ：用同一数据与请求量比较冷、暖缓存的命中率、延迟和数据库负载。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF",
      "app.cache.enabled=true",
      "app.fullpower.reactive.enabled=false",
      "app.cache.ttl-seconds=120"
    })
@ActiveProfiles("core-user-test")
@Import({PersonnelManagementHttpFixture.LockFixtures.class, RedisCacheTestFixture.Loopback.class})
class R49CacheBaselineHttpTest extends PersonnelManagementHttpFixture {
  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String SELF = "/api/me";

  @Autowired
  private MeterRegistry meters;

  @Autowired
  private CacheManager caches;

  /** 基线用例使用独立 Redis 键前缀。 */
  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    RedisCacheTestFixture.register(registry);
  }

  /** 每次从空缓存开始，冷相位逐请求清空以模拟持续未命中。 */
  @BeforeEach
  void resetCache() {
    RedisCacheTestFixture.requireAvailable();
    RedisCacheTestFixture.clear(caches);
  }

  /** 本人身份和权限使用相同账号与请求量记录冷暖对照。 */
  @Test
  @DisplayName("TC-R49 管理读接口的冷暖缓存基线")
  void R49_RecordColdAndWarmBaseline() throws Exception {
    String jwt = token(DEPT);
    RedisCacheBaseline baseline = new RedisCacheBaseline(caches, meters, entityManagerFactory);
    baseline.sample(SELF_PERMISSIONS, CacheNames.PERMISSIONS,
        () -> success(request("GET", SELF_PERMISSIONS, jwt, null), 200), true);
    baseline.sample(SELF, CacheNames.IDENTITY,
        () -> success(request("GET", SELF, jwt, null), 200), true);
    baseline.write("cache-baseline.json");
  }
}
