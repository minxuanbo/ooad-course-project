package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;

/** R40 的本机 Redis 夹具，仅使用显式端口和本次测试生成的键前缀。 */
public final class RedisCacheTestFixture {
  private static final String HOST = "127.0.0.1";
  private static final String PORT = System.getenv("RBAC_CACHE_REDIS_PORT");

  private RedisCacheTestFixture() {}

  /** Spring 上下文使用独立前缀，禁止从环境切换到远程 Redis。 */
  public static void register(DynamicPropertyRegistry registry) {
    String namespace = "r37-" + UUID.randomUUID();
    registry.add("r40.redis.port", () -> PORT == null ? 1 : Integer.parseInt(PORT));
    registry.add("app.cache.namespace", () -> namespace);
  }

  /** 固定测试连接为 standalone 回环，覆盖环境中的 URL、Sentinel 和集群配置。 */
  @TestConfiguration(proxyBeanMethods = false)
  public static class Loopback {
    /** 只使用本次测试注册的端口。 */
    @Bean
    RedisConnectionDetails isolatedRedis(
        @Value("${r40.redis.port:1}")
        int port) {
      return new RedisConnectionDetails() {
        /** 测试客户端只连接本机为本次测试指定的 Redis 端口。 */
        @Override
        public Standalone getStandalone() {
          return Standalone.of(HOST, port);
        }
      };
    }
  }

  /** 未请求 Redis 回归时跳过。显式选择端口后，连接失败是测试失败。 */
  public static void requireAvailable() {
    assumeTrue(PORT != null, "请提供一次性 Redis 的回环端口 RBAC_CACHE_REDIS_PORT");
    try (Socket socket = new Socket()) {
      socket.connect(new InetSocketAddress(HOST, Integer.parseInt(PORT)), 1000);
      assertTrue(socket.isConnected());
    } catch (IOException exception) {
      throw new AssertionError("隔离 Redis 连接失败", exception);
    }
  }

  /** 只按 Spring Cache 的测试前缀清理。 */
  public static void clear(CacheManager caches) {
    for (String name : caches.getCacheNames()) {
      caches.getCache(name).clear();
    }
  }
}
