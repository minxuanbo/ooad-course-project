package com.municipal.rbaccore.r40;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RedisCacheTestFixture;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import com.municipal.rbaccore.service.port.cache.CacheNames;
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

/** 验证会话与已缓存的本人权限相互独立。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.cache.enabled=true",
      "app.cache.ttl-seconds=60"
    })
@ActiveProfiles("core-user-test")
@Import({PersonnelManagementHttpFixture.LockFixtures.class, RedisCacheTestFixture.Loopback.class})
class R40FunctionalSessionCacheTest extends PersonnelManagementHttpFixture {
  private static final String LOGOUT = "/api/auth/logout";
  private static final String PERMISSIONS_PATH = "/api/me/permissions";

  @Autowired
  private MeterRegistry meters;

  @Autowired
  private CacheManager caches;

  /** 每个 Spring 上下文独享 Redis 键前缀。 */
  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    RedisCacheTestFixture.register(registry);
  }

  /** 每个用例从空缓存开始，避免读取其他测试写入的同名键。 */
  @BeforeEach
  void resetCache() {
    RedisCacheTestFixture.requireAvailable();
    RedisCacheTestFixture.clear(caches);
  }

  /** 会话注销先于缓存查询，另一会话仍可命中自己的有效权限投影。 */
  @Test
  @DisplayName("TC-R40 缓存预热后退出会话不再命中且同账号其他会话继续可用")
  void R40_revokedSessionCannotReuseCache() throws Exception {
    String first = token(DEPT);
    String second = token(DEPT);
    JsonNode expected = success(request("GET", PERMISSIONS_PATH, first, null), 200);
    double before = hits();
    assertEquals(expected, success(request("GET", PERMISSIONS_PATH, second, null), 200));
    assertEquals(before + 1, hits());
    assertEquals(200, request("POST", LOGOUT, first, null).getStatusCode().value());
    double afterLogout = hits();
    assertEquals(401, request("GET", PERMISSIONS_PATH, first, null).getStatusCode().value());
    assertEquals(afterLogout, hits());
    assertEquals(expected, success(request("GET", PERMISSIONS_PATH, second, null), 200));
  }

  /** 读取实际缓存命中计数，区分数据库重算和命中。 */
  private double hits() {
    return meters.counter(
        "rbac.cache.requests", "cache", CacheNames.PERMISSIONS, "result", "hit").count();
  }
}
