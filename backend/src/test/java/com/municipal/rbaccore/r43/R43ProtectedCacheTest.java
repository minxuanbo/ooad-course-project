package com.municipal.rbaccore.r43;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.cache.JsonRedisCache;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.env.MockEnvironment;

/** 核对 Redis 只接收认证密文，合法命中仍返回同一个投影。 */
class R43ProtectedCacheTest {
  /** 用虚构姓名检查存储边界，并通过真实保护组件回读。 */
  @Test
  @DisplayName("TC-R43 Redis 身份投影保存密文并可正常回读")
  void R43_ProtectsProjectionBeforeRedisWrite() {
    byte[] aes = new byte[32];
    byte[] hmac = new byte[32];
    hmac[0] = 1;
    MockEnvironment environment = new MockEnvironment()
        .withProperty("RBAC_PROTECTION_VERSION", "unit")
        .withProperty("RBAC_PROTECTION_AES_KEY", Base64.getEncoder().encodeToString(aes))
        .withProperty("RBAC_PROTECTION_HMAC_KEY", Base64.getEncoder().encodeToString(hmac));
    PersonnelProtection protection = new PersonnelProtection(environment);
    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    ValueOperations<String, String> values = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    Duration ttl = Duration.ofSeconds(60);
    JsonRedisCache cache = new JsonRedisCache("r44", "identity", String.class, redis,
        new ObjectMapper(), ttl, new SimpleMeterRegistry(), protection);
    String identity = "虚构姓名";
    String storageKey = "r44:cache:identity:protected:principal";
    cache.put("principal", identity);

    ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
    verify(values).set(eq(storageKey), stored.capture(), eq(ttl));
    assertFalse(stored.getValue().contains(identity));
    when(values.get(storageKey)).thenReturn(stored.getValue());
    assertNotNull(cache.get("principal"));
    assertEquals(identity, cache.get("principal", String.class));
  }
}
