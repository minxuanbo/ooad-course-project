package com.municipal.rbaccore.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 按命名空间创建固定值类型的 JSON Redis 缓存，未登记名称不隐式开放。 */
public class JsonRedisCacheManager implements CacheManager {
  private final StringRedisTemplate redis;
  private final ObjectMapper mapper;
  private final Duration ttl;
  private final String namespace;
  private final Map<String, Class<?>> types;
  private final MeterRegistry meters;
  private final PersonnelProtection protection;
  private final ConcurrentMap<String, Cache> caches = new ConcurrentHashMap<>();

  /** 只接受启动时明确登记的结果类型，防止任意缓存名写入无法还原的对象。 */
  public JsonRedisCacheManager(
      StringRedisTemplate redis,
      ObjectMapper mapper,
      Duration ttl,
      String namespace,
      Map<String, Class<?>> types,
      MeterRegistry meters,
      PersonnelProtection protection) {
    this.redis = redis;
    this.mapper = mapper;
    if (!namespace.matches("[A-Za-z0-9_-]+") || ttl.isZero() || ttl.isNegative()) {
      throw new IllegalArgumentException("Redis 缓存前缀或有效期配置无效");
    }
    this.ttl = ttl;
    this.namespace = namespace;
    this.types = Map.copyOf(types);
    this.meters = meters;
    this.protection = protection;
  }

  /** 未登记名称返回 null，调用方按无缓存执行。 */
  @Override
  public Cache getCache(String name) {
    Class<?> type = types.get(name);
    return type == null
        ? null
        : caches.computeIfAbsent(
            name, key -> new JsonRedisCache(namespace, key, type, redis, mapper, ttl, meters, protection));
  }

  /** 暴露已配置的命名空间，便于监控识别。 */
  @Override
  public Collection<String> getCacheNames() {
    return types.keySet();
  }
}
