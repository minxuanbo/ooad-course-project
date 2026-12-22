package com.municipal.rbaccore.r46;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.shared.RedisCacheBaseline;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManagerFactory;
import com.municipal.rbaccore.shared.RedisCacheTestFixture;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** R46 ：外部应用身份投影缓存保持逐请求准入，并按应用作用域失效。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174",
      "app.cache.enabled=true",
      "app.cache.ttl-seconds=30",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-resource-test")
@Import(RedisCacheTestFixture.Loopback.class)
class R46ApplicationIdentityCacheHttpTest extends ExternalIdentityContractFixture {
  private static final String SYSTEM = "/api/systems/2";

  @Autowired
  private CacheManager caches;

  @Autowired
  private MeterRegistry meters;

  @Autowired
  private EntityManagerFactory entityManagerFactory;

  /** 每个 Spring 上下文独享 Redis 键前缀。 */
  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    RedisCacheTestFixture.register(registry);
  }

  /** 每个用例使用空的专用 Redis 命名空间，避免身份投影跨用例串场。 */
  @BeforeEach
  void resetCache() {
    RedisCacheTestFixture.requireAvailable();
    RedisCacheTestFixture.clear(caches);
    jdbc.update("INSERT INTO application_profiles(system_id,login_permission_code) VALUES(2,'LOGIN')"
        + " ON DUPLICATE KEY UPDATE login_permission_code='LOGIN'");
  }

  /** 命中缓存时不重建角色与权限投影，任一写请求提交后下一次按新状态判断。 */
  @Test
  @DisplayName("TC-R46 应用身份缓存命中与写后失效")
  void R46_ApplicationViewCacheHitAndInvalidate() {
    String token = courseLogin();
    assertTrue(
        request(CHECK, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());

    assertTrue(request(CHECK, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    String admin = adminLogin();
    List<Long> retained = jdbc.queryForList(
        "SELECT permission_id FROM role_permissions WHERE role_id=2 AND permission_id<>101",
        Long.class);
    request(ROLE_PERMISSIONS, HttpMethod.PUT, admin, Map.of("ids", retained), 200);
    assertFalse(
        request(CHECK, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    JsonNode refreshed = request(ME, HttpMethod.GET, token, null, 200);
    assertTrue(
        refreshed.path("permissions").valueStream().noneMatch(code -> "MTR".equals(code.asText())));

    List<Long> withoutLogin = retained.stream().filter(id -> id != 100L).toList();
    request(ROLE_PERMISSIONS, HttpMethod.PUT, admin, Map.of("ids", withoutLogin), 200);
    assertEquals("APPLICATION_ACCESS_DENIED",
        request(ME, HttpMethod.GET, token, null, 403).path("code").asText());
    assertEquals("APPLICATION_ACCESS_DENIED", request(LOGIN, HttpMethod.POST, null,
        Map.of("username", "r29-employee", "password", PASSWORD,
            "systems", List.of("course-project-management")),
        403).path("code").asText());
    request(ROLE_PERMISSIONS, HttpMethod.PUT, admin, Map.of("ids", retained), 200);

    // 应用停用由逐请求准入先于缓存判断，旧令牌下一请求立即被拒绝。
    request(
        SYSTEM,
        HttpMethod.PATCH,
        admin,
        Map.of("enabled", false),
        200);
    JsonNode denied = request(ME, HttpMethod.GET, token, null, 403);
    assertEquals("APPLICATION_ACCESS_DENIED", denied.path("code").asText());
  }
  /** 同一人员在两个启用应用的查询各自使用独立角色权限投影。 */
  @Test
  @DisplayName("TC-R46 同一人员的外部应用缓存按受众隔离")
  void R46_ApplicationAudienceHasItsOwnCacheKey() {
    jdbc.update("INSERT INTO systems(id,code,name,enabled,connection_status)"
        + " VALUES(43,'r43-second-app','隔离应用',1,'CONNECTED')");
    jdbc.update("INSERT INTO permissions(id,system_id,code,name,type,enabled)"
        + " VALUES(430,43,'R46_ONLY','隔离应用权限','BUTTON',1)");
    jdbc.update("INSERT INTO role_permissions(role_id,permission_id) VALUES(2,430)");
    fixtureData().rolePermissions(2);
    String course = courseLogin();
    String other = request(LOGIN, HttpMethod.POST, null,
        Map.of("username", "r29-employee", "password", PASSWORD,
            "systems", List.of("r43-second-app")), 200).path("accessToken").asText();
    assertTrue(request(CHECK, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
    assertFalse(request(CHECK, HttpMethod.GET, other, null, 200).path("allowed").asBoolean());
    assertTrue(request(CHECK, HttpMethod.GET, course, null, 200).path("allowed").asBoolean());
  }

  /** 按固定业务请求量分别测量外部身份、短码及操作门禁。 */
  @Test
  @DisplayName("TC-R46 外部三项读接口的冷暖缓存基线")
  void R46_RecordExternalColdAndWarmBaseline() throws Exception {
    String token = courseLogin();
    RedisCacheBaseline baseline = new RedisCacheBaseline(caches, meters, entityManagerFactory);
    for (String path : List.of(ME, CHECK, API_AUTHORITY)) {
      baseline.sample(path, CacheNames.APPLICATION_IDENTITY,
          () -> request(path, HttpMethod.GET, token, null, 200), false);
    }
    baseline.write("cache-external-baseline.json");
  }
}
