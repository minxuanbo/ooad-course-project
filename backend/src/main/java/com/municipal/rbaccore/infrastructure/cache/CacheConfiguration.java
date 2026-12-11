package com.municipal.rbaccore.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.port.auth.IdentityResult;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 按运行配置装配 Spring Cache：显式开启时使用 Redis，默认保持无缓存回退。 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfiguration {
  /** 开启缓存时只登记三类可安全按作用域还原的只读结果。 */
  @Bean
  @ConditionalOnProperty(name = "app.cache.enabled", havingValue = "true")
  CacheManager redisCacheManager(
      StringRedisTemplate redis,
      ObjectMapper mapper,
      MeterRegistry meters,
      PersonnelProtection protection,
      @Value("${app.cache.ttl-seconds:60}")
          long ttlSeconds,
      @Value("${app.cache.namespace:rbac}")
          String namespace) {
    return new JsonRedisCacheManager(
        redis,
        mapper,
        Duration.ofSeconds(ttlSeconds),
        namespace,
        Map.of(
            CacheNames.IDENTITY,
            IdentityResult.class,
            CacheNames.PERMISSIONS,
            EffectivePermissionsResult.class,
            CacheNames.APPLICATION_IDENTITY,
            ApplicationIdentityResult.class),
        meters,
        protection);
  }

  /** 未开启缓存或测试默认配置下，注解照常存在但读写不落存储。 */
  @Bean
  @ConditionalOnProperty(
      name = "app.cache.enabled",
      havingValue = "false",
      matchIfMissing = true)
  CacheManager noOpCacheManager() {
    return new NoOpCacheManager();
  }
}
