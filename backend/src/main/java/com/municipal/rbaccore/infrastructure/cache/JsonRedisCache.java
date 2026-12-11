package com.municipal.rbaccore.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.springframework.cache.Cache;
import org.springframework.cache.support.SimpleValueWrapper;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 以带认证的加密字符串保存 JSON 投影的 Spring Cache 实现。
 *
 * <p>值类型按缓存命名空间固定，读取时不依赖 Jackson 类型标记；序列化或连接失败均按未命中降级，
 * 不把缓存故障传递为业务错误。
 */
public class JsonRedisCache implements Cache {
  private static final int CLEAR_BATCH_SIZE = 100;

  private final String prefix;

  private final String name;
  private final Class<?> valueType;
  private final StringRedisTemplate redis;
  private final ObjectMapper mapper;
  private final Duration ttl;
  private final MeterRegistry meters;
  private final PersonnelProtection protection;

  /** 命名空间、目标类型和 TTL 在装配时固定，业务键只描述作用域与版本。 */
  public JsonRedisCache(
      String namespace,
      String name,
      Class<?> valueType,
      StringRedisTemplate redis,
      ObjectMapper mapper,
      Duration ttl,
      MeterRegistry meters,
      PersonnelProtection protection) {
    this.prefix = namespace + ":cache:" + name + ":protected:";
    this.name = name;
    this.valueType = valueType;
    this.redis = redis;
    this.mapper = mapper;
    this.ttl = ttl;
    this.meters = meters;
    this.protection = protection;
  }

  /** 返回稳定命名空间，供缓存统计和排障识别。 */
  @Override
  public String getName() {
    return name;
  }

  /** 暴露真实 Redis 模板，Web 层不直接使用。 */
  @Override
  public Object getNativeCache() {
    return redis;
  }

  /** 读取当前键的 JSON 并还原为目标类型；任何 Redis 或 JSON 异常都视为未命中。 */
  @Override
  public ValueWrapper get(Object key) {
    try {
      String storageKey = storageKey(key);
      String sealed = redis.opsForValue().get(storageKey);
      if (sealed == null) {
        record("miss");
        return null;
      }
      String json = protection.decrypt(cachePurpose(storageKey), sealed);
      Object value = mapper.readValue(json, valueType);
      if (value == null) {
        record("error");
        return null;
      }
      record("hit");
      return new SimpleValueWrapper(value);
    } catch (Exception exception) {
      record("error");
      return null;
    }
  }

  /** 按调用方声明类型读取，类型不匹配时由 Spring 默认语义返回 null。 */
  @Override
  public <T> T get(Object key, Class<T> type) {
    ValueWrapper wrapper = get(key);
    if (wrapper == null) {
      return null;
    }
    Object value = wrapper.get();
    return type.isInstance(value) ? type.cast(value) : null;
  }

  /** 命中返回缓存；未命中时由调用方加载并回写，加载失败不缓存。 */
  @Override
  @SuppressWarnings("unchecked")
  public <T> T get(Object key, Callable<T> valueLoader) {
    ValueWrapper wrapper = get(key);
    if (wrapper != null) {
      return (T) wrapper.get();
    }
    try {
      T value = valueLoader.call();
      put(key, value);
      return value;
    } catch (Exception exception) {
      throw new ValueRetrievalException(key, valueLoader, exception);
    }
  }

  /** 写入带 TTL 的 JSON；序列化或连接失败直接跳过，不影响业务结果。 */
  @Override
  public void put(Object key, Object value) {
    if (value == null) {
      return;
    }
    try {
      String storageKey = storageKey(key);
      String sealed = protection.encrypt(cachePurpose(storageKey), mapper.writeValueAsString(value));
      redis.opsForValue().set(storageKey, sealed, ttl);
    } catch (Exception exception) {
      // 缓存写失败按未命中处理，下一次请求仍可回退数据库。
    }
  }

  /** 精确删除一个作用域键。 */
  @Override
  public void evict(Object key) {
    try {
      redis.delete(storageKey(key));
    } catch (RuntimeException exception) {
      // 删除失败依赖 TTL 回收。
    }
  }

  /** 清理整个命名空间，供运维或测试显式重置使用。 */
  @Override
  public void clear() {
    ScanOptions options = ScanOptions.scanOptions().match(prefix + "*").count(CLEAR_BATCH_SIZE).build();
    try (Cursor<String> cursor = redis.scan(options)) {
      List<String> batch = new ArrayList<>(CLEAR_BATCH_SIZE);
      while (cursor.hasNext()) {
        batch.add(cursor.next());
        if (batch.size() == CLEAR_BATCH_SIZE) {
          redis.delete(batch);
          batch.clear();
        }
      }
      if (!batch.isEmpty()) {
        redis.delete(batch);
      }
    } catch (RuntimeException exception) {
      // 清理失败依赖 TTL 回收。
    }
  }

  /** 稳定键包含命名空间、调用方版本与作用域，实例之间共享同一份 Redis。 */
  private String storageKey(Object key) {
    return prefix + key;
  }

  /** 将密文绑定到完整缓存键，保留用途、主体及授权版本隔离。 */
  private String cachePurpose(String storageKey) {
    return "redis-projection:" + storageKey;
  }

  /** 按命名空间记录命中、未命中与故障，供基线采集和部署监控读取。 */
  private void record(String result) {
    try {
      meters.counter("rbac.cache.requests", "cache", name, "result", result).increment();
    } catch (RuntimeException exception) {
      // 指标失败不影响缓存语义。
    }
  }
}
