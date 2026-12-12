package com.municipal.rbaccore.infrastructure.reactive;

import com.municipal.rbaccore.infrastructure.cache.ProtectedCacheProjection;
import com.municipal.rbaccore.infrastructure.logging.LayerLoggingAspect;
import com.municipal.rbaccore.service.fullpower.read.ReactiveIdentityCache;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;

/** 复用同步缓存的密钥、密文用途、命名空间和 JSON 投影。 */
@RequiredArgsConstructor
public final class ReactiveRedisIdentityCache implements ReactiveIdentityCache {
  private final boolean enabled;
  private final String namespace;
  private final Duration ttl;
  private final Duration timeout;
  private final ReactiveStringRedisTemplate redis;
  private final ProtectedCacheProjection projection;
  private final MeterRegistry meters;

  /** 开关与原 Spring Cache 一致，禁用时延用当前数据库快照。 */
  @Override
  public boolean enabled() {
    return enabled;
  }

  /** Redis 异常视为未命中，仅原始数据源失败才传播到 HTTP。 */
  @Override
  public <T> Mono<T> read(String name, String key, Class<T> type, Supplier<Mono<T>> origin) {
    String storageKey = ProtectedCacheProjection.prefix(namespace, name) + key;
    Mono<T> operation = Mono.defer(() -> redis.opsForValue().get(storageKey))
        .timeout(timeout)
        .switchIfEmpty(Mono.defer(() -> {
          record(name, "miss");
          return Mono.empty();
        }))
        .flatMap(sealed -> Mono.fromCallable(() -> {
          T value = projection.decode(storageKey, sealed, type);
          if (value == null) throw new IllegalStateException("缓存投影为空");
          record(name, "hit");
          return value;
        }))
        .onErrorResume(failure -> {
          record(name, "error");
          return Mono.empty();
        })
        .switchIfEmpty(Mono.defer(origin).flatMap(value ->
            Mono.fromCallable(() -> projection.encode(storageKey, value))
                .flatMap(sealed -> redis.opsForValue().set(storageKey, sealed, ttl))
                .timeout(timeout)
                .onErrorResume(failure -> Mono.empty())
                .thenReturn(value)));
    return LayerLoggingAspect.observe("ReactiveRedisIdentityCache.read", operation);
  }

  /** 使用既有指标读出两种适配器的缓存命中与故障。 */
  private void record(String name, String result) {
    meters.counter("rbac.cache.requests", "cache", name, "result", result).increment();
  }
}
