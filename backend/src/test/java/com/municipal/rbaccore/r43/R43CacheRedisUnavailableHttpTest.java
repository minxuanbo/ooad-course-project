package com.municipal.rbaccore.r43;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** R33：Redis 不可用时缓存按未命中降级，受控读取仍由数据库完成。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.cache.enabled=true",
      "spring.data.redis.host=127.0.0.1",
      "spring.data.redis.port=1",
      "spring.data.redis.timeout=200ms",
      "spring.data.redis.connect-timeout=200ms"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R43CacheRedisUnavailableHttpTest extends PersonnelManagementHttpFixture {
  private static final String SELF_PERMISSIONS = "/api/me/permissions";
  private static final String SELF = "/api/me";

  /** Redis 连接失败不得把缓存故障转成业务错误，响应仍需真实命中数据库。 */
  @Test
  @DisplayName("TC-R43 Redis 不可用时回退数据库")
  void R43_RedisUnavailableFallsBackToDatabase() throws Exception {
    String jwt = token(DEPT);
    JsonNode permissions = success(request("GET", SELF_PERMISSIONS, jwt, null), 200);
    assertNotNull(find(permissions, "rbac.login"));
    JsonNode me = success(request("GET", SELF, jwt, null), 200);
    assertEquals("t11-dept", me.path("user").path("username").asText());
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
