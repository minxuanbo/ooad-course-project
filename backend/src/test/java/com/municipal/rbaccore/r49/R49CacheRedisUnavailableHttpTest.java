package com.municipal.rbaccore.r49;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import com.municipal.rbaccore.shared.RedisCacheTestFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** R49 ：Redis 不可用时缓存按未命中降级，受控读取仍由数据库完成。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.cache.enabled=true",
      "r49.redis.port=1",
      "spring.data.redis.timeout=200ms",
      "spring.data.redis.connect-timeout=200ms"
    })
@ActiveProfiles("core-user-test")
@Import({PersonnelManagementHttpFixture.LockFixtures.class, RedisCacheTestFixture.Loopback.class})
class R49CacheRedisUnavailableHttpTest extends PersonnelManagementHttpFixture {
  private static final String ROLE_BY_ID = "/api/roles/%s";
  private static final String USER_ROLES = "/api/users/%s/roles";

  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String SELF = "/api/me";

  /** Redis 连接失败不得把缓存故障转成业务错误，响应仍需真实命中数据库。 */
  @Test
  @DisplayName("TC-R49 Redis 不可用时回退数据库")
  void R49_RedisUnavailableFallsBackToDatabase() throws Exception {
    String jwt = token(DEPT);
    JsonNode permissions = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    assertNotNull(find(permissions, "rbac.login"));
    JsonNode me = success(request("GET", SELF, jwt, null), 200);
    assertEquals("t11-dept", me.path("user").path("username").asText());
  }

  /** Redis 不在线时，授权写事务仍提交新的授权版本，非法请求不更新版本。 */
  @Test
  @DisplayName("TC-R49 Redis 不可用时授权版本仍随 MySQL 提交")
  void R49_AuthorizationVersionFollowsDatabaseCommit() throws Exception {
    String before = version();
    String admin = token(ROOT);
    success(
        request("PATCH", ROLE_BY_ID.formatted(personnelRoleId), admin, java.util.Map.of("name", "刷新授权版本")),
        200);
    String committed = version();
    assertNotEquals(before, committed);
    assertEquals(400, request("PUT", USER_ROLES.formatted(employeeUserId), admin,
        java.util.Map.of("ids", java.util.List.of(0))).getStatusCode().value());
    assertEquals(committed, version());
    jdbc.update("UPDATE import_sources SET source_key='旧总公司'"
        + " WHERE source_type='ORGANIZATION' AND source_key='总公司'");
    assertNotEquals(committed, version());
  }

  /** 读取与授权关系在同一数据库事务维护的版本。 */
  private String version() {
    return jdbc.queryForObject("SELECT version FROM authorization_cache_state WHERE id=1", String.class);
  }

  /** 按稳定编码定位本人有效权限项。 */
  private JsonNode find(JsonNode body, String code) {
    for (JsonNode item : body.path("permissions")) {
      if (code.equals(item.path("code").asText())) {
        return item;
      }
    }
    return null;
  }
}
