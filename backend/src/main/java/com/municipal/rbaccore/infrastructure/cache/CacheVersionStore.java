package com.municipal.rbaccore.infrastructure.cache;

import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 以 Redis 共享版本号为读缓存分组，写请求提交后整体推进版本。
 *
 * <p>版本读取失败返回 0，缓存实现随后按未命中处理并回退数据库；写失败时旧版本结果仅由 TTL 兜底。
 */
@Component("cacheVersion")
public class CacheVersionStore {
  private static final String VERSION_KEY = "rbac:cache:version";

  private final StringRedisTemplate redis;
  private final boolean enabled;
  private final AtomicLong fallback = new AtomicLong(-1L);

  /** 只有显式开启缓存的部署才访问 Redis。 */
  public CacheVersionStore(
      StringRedisTemplate redis,
      @Value("${app.cache.enabled:false}")
          boolean enabled) {
    this.redis = redis;
    this.enabled = enabled;
  }

  /**
   * 读取当前共享版本；Redis 不可用时返回本次调用独有的负数版本。
   *
   * <p>负数版本不会与任何已写缓存键相同，因此版本读取失败只会造成未命中并回退数据库，
   * 不会误用旧版本快照。
   */
  public long current() {
    if (!enabled) {
      return 0L;
    }
    try {
      String value = redis.opsForValue().get(VERSION_KEY);
      return value == null ? 0L : Long.parseLong(value);
    } catch (RuntimeException exception) {
      return fallback.getAndDecrement();
    }
  }

  /** 写请求完成后推进版本，使所有实例的下一读请求按新授权事实重算。 */
  public void bump() {
    if (!enabled) {
      return;
    }
    try {
      redis.opsForValue().increment(VERSION_KEY);
    } catch (RuntimeException exception) {
      // 缓存失效降级到 TTL，不反向影响已提交的业务事务。
    }
  }
}
