package com.municipal.rbaccore.infrastructure.cache;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.env.MockEnvironment;

/** 缓存适配器须保持 Spring 加载、失效和异常传播语义。 */
class R49CacheContractTest {
  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  private final ObjectMapper mapper = new ObjectMapper();
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final PersonnelProtection protection = protection();

  /** 仅用于本地投影的两把不同测试密钥。 */
  private static PersonnelProtection protection() {
    byte[] key = new byte[32];
    String aes = Base64.getEncoder().encodeToString(key);
    key[0] = 1;
    return new PersonnelProtection(
        new MockEnvironment()
            .withProperty("RBAC_PROTECTION_VERSION", "unit")
            .withProperty("RBAC_PROTECTION_AES_KEY", aes)
            .withProperty("RBAC_PROTECTION_HMAC_KEY", Base64.getEncoder().encodeToString(key)));
  }

  /** 固定唯一的投影类型以验证未知名称不会创建缓存。 */
  private JsonRedisCacheManager manager(String prefix, long seconds) {
    return new JsonRedisCacheManager(
        redis,
        mapper,
        Duration.ofSeconds(seconds),
        prefix,
        Map.of("me", String.class),
        meters,
        protection);
  }

  /** 配置错误必须在第一次读之前暴露。 */
  @Test
  @DisplayName("TC-R49 拒绝非法命名空间、非正有效期和缺失的版本表")
  void R49_rejectInvalidCacheSettings() {
    assertThrows(IllegalArgumentException.class, () -> manager("a:*", 1));
    assertThrows(IllegalArgumentException.class, () -> manager("a", 0));
    assertThrows(IllegalArgumentException.class, () -> manager("a", -1));
    assertNull(manager("a", 1).getCache("unknown"));
    EntityManager entity = mock(EntityManager.class);
    PersistenceException missing = new PersistenceException("版本表缺失");
    when(entity.createNativeQuery(anyString())).thenThrow(missing);
    CacheVersionStore store = new CacheVersionStore(entity, true);
    assertSame(
        missing,
        assertThrows(IllegalStateException.class, store::verifyEnabledDatabase).getCause());
  }

  /** 缓存命中不得重复调用加载器，失败时保留业务异常。 */
  @Test
  @DisplayName("TC-R49 缓存区分未命中、类型不匹配、空投影和加载器失败")
  @SuppressWarnings("unchecked")
  void R49_loadOnlyOnMiss() throws Exception {
    Cache cache = manager("team", 60).getCache("me");
    assertSame(redis, cache.getNativeCache());
    ValueOperations<String, String> values = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    String key = "team:cache:me:protected:1";
    AtomicReference<String> sealed = new AtomicReference<>();
    when(values.get(key)).thenAnswer(call -> sealed.get());
    doAnswer(
            call -> {
              sealed.set(call.getArgument(1));
              return null;
            })
        .when(values)
        .set(eq(key), anyString(), eq(Duration.ofSeconds(60)));
    assertNull(cache.get(1, String.class));
    assertEquals("授权", cache.get(1, () -> "授权"));
    assertEquals(
        "授权",
        cache.get(
            1,
            () -> {
              throw new AssertionError();
            }));
    assertNull(cache.get(1, Long.class));
    cache.put(1, null);
    assertEquals("授权", cache.get(1, String.class));
    sealed.set(new ProtectedCacheProjection(mapper, protection).encode(key, null));
    assertNull(cache.get(1));
    assertEquals(1, meters.get("rbac.cache.requests").tag("result", "error").counter().count());
    IllegalStateException failure = new IllegalStateException("查询失败");
    assertSame(
        failure,
        assertThrows(
                Cache.ValueRetrievalException.class,
                () ->
                    cache.get(
                        2,
                        () -> {
                          throw failure;
                        }))
            .getCause());
  }

  /** 真实游标边界为一百条，提交后清空批次不应影响已发出的删除。 */
  @Test
  @DisplayName("TC-R49 满批后继续删除尾批，清理和指标失败时保留回源路径")
  @SuppressWarnings("unchecked")
  void R49_clearInBatches() {
    MeterRegistry broken = mock(MeterRegistry.class);
    when(broken.counter(anyString(), any(String[].class))).thenThrow(new IllegalStateException());
    Cache cache =
        new JsonRedisCache(
            "team", "me", String.class, redis, mapper, Duration.ofMinutes(1), broken, protection);
    List<String> keys =
        IntStream.range(0, 101).mapToObj(i -> "team:cache:me:protected:" + i).toList();
    Cursor<String> cursor = mock(Cursor.class);
    java.util.Iterator<String> it = keys.iterator();
    when(cursor.hasNext()).thenAnswer(call -> it.hasNext());
    when(cursor.next()).thenAnswer(call -> it.next());
    when(redis.scan(any(ScanOptions.class)))
        .thenReturn(cursor)
        .thenThrow(new IllegalStateException());
    List<List<String>> batches = new java.util.ArrayList<>();
    when(redis.delete(anyCollection()))
        .thenAnswer(
            call -> {
              batches.add(List.copyOf(call.getArgument(0)));
              return 1L;
            });
    cache.clear();
    assertEquals(List.of(keys.subList(0, 100), keys.subList(100, 101)), batches);
    verify(cursor).close();
    assertDoesNotThrow(cache::clear);
    cache.evict(1);
    verify(redis).delete(keys.get(1));
    when(redis.delete(keys.getFirst())).thenThrow(new IllegalStateException());
    assertDoesNotThrow(() -> cache.evict(0));
    verify(redis).delete(keys.getFirst());
    when(redis.opsForValue()).thenThrow(new IllegalStateException());
    assertNull(cache.get(0));
  }
}
