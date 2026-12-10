package com.municipal.rbaccore.r43;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ExternalIdentityContractFixture;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** R22：外部应用身份投影缓存保持逐请求准入，并按应用作用域失效。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-resource-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://127.0.0.1:5174",
      "app.cache.enabled=true",
      "app.cache.ttl-seconds=3",
      "spring.data.redis.host=${RBAC_CACHE_REDIS_HOST:127.0.0.1}",
      "spring.data.redis.port=${RBAC_CACHE_REDIS_PORT:6380}"
    })
@ActiveProfiles("core-resource-test")
class R43ApplicationIdentityCacheHttpTest extends ExternalIdentityContractFixture {
  private static final String ROLE_PATCH = "/api/roles/2";
  private static final String REDIS_HOST =
      System.getenv().getOrDefault("RBAC_CACHE_REDIS_HOST", "127.0.0.1");
  private static final int REDIS_PORT =
      Integer.parseInt(System.getenv().getOrDefault("RBAC_CACHE_REDIS_PORT", "6380"));

  /** 每个用例使用空的专用 Redis 命名空间，避免身份投影跨用例串场。 */
  @BeforeEach
  void resetCache() {
    assumeTrue(redisAvailable(), "本机隔离 Redis 未启动");
    flushRedis();
  }

  /** 命中缓存时不重建角色与权限投影，任一写请求提交后下一次按新状态判断。 */
  @Test
  @DisplayName("TC-R43 应用身份缓存命中与写后失效")
  void R43_ApplicationViewCacheHitAndInvalidate() {
    String token = courseLogin();
    assertTrue(
        request(CHECK, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());

    // 绕过 HTTP 直接撤回权限，模拟缓存有效期内数据库事实已被修改。
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2 AND permission_id=101");
    assertTrue(
        request(CHECK, HttpMethod.GET, token, null, 200).path("allowed").asBoolean(),
        "TTL 内应继续使用缓存的权限投影");
    assertTrue(
        request(ME, HttpMethod.GET, token, null, 200)
            .path("permissions")
            .valueStream()
            .anyMatch(code -> "MTR".equals(code.asText())));

    // 管理端成功写事务提交后推进共享版本，外部会话下一请求立即失效。
    String admin = adminLogin();
    request(
        ROLE_PATCH,
        HttpMethod.PATCH,
        admin,
        Map.of("name", "课程教师-缓存失效"),
        200);
    assertFalse(
        request(CHECK, HttpMethod.GET, token, null, 200).path("allowed").asBoolean());
    JsonNode refreshed = request(ME, HttpMethod.GET, token, null, 200);
    assertTrue(
        refreshed.path("permissions").valueStream().noneMatch(code -> "MTR".equals(code.asText())));

    // 应用停用由逐请求准入先于缓存判断，旧令牌下一请求立即被拒绝。
    request(
        "/api/systems/2",
        HttpMethod.PATCH,
        admin,
        Map.of("enabled", false),
        200);
    JsonNode denied = request(ME, HttpMethod.GET, token, null, 403);
    assertEquals("APPLICATION_ACCESS_DENIED", denied.path("code").asText());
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
    try (Socket socket = new Socket(REDIS_HOST, REDIS_PORT)) {
      socket.setSoTimeout(2000);
      OutputStream output = socket.getOutputStream();
      output.write("FLUSHDB\r\n".getBytes(StandardCharsets.US_ASCII));
      output.flush();
      socket.getInputStream().read();
    } catch (IOException exception) {
      throw new AssertionError("清理本机隔离 Redis 失败", exception);
    }
  }
}
