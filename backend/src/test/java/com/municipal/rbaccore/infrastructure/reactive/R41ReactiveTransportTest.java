package com.municipal.rbaccore.infrastructure.reactive;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.cache.ProtectedCacheProjection;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.ReactiveIdentityUseCase;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.ServletConfig;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.mock.web.*;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Mono;

/** 从 Servlet 交接、缓存回源与取消信号检查响应式入口。 */
class R41ReactiveTransportTest {
  private static final String ROLE_LIST = "/api/roles";
  private static final String EXTERNAL_ME = "/auth/me";

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final ReactiveIdentityUseCase identities = mock(ReactiveIdentityUseCase.class);
  private final R2dbcIdentitySource source = mock(R2dbcIdentitySource.class);
  private final ReactiveIdentityHttp handler =
      new ReactiveIdentityHttp(
          identities,
          source,
          List.of("https://unit.example"),
          Duration.ofSeconds(5),
          mock(AuditWriter.class),
          new ObjectMapper(),
          meters);

  /** 模拟真实容器注册，验证不匹配请求仍交给原过滤链。 */
  @Test
  @DisplayName("TC-R41 路由开关只接管匹配的 GET 请求")
  void R41_preservesDispatcher() throws Exception {
    for (boolean enabled : List.of(true, false)) {
      ReactiveIdentityRouting routing = new ReactiveIdentityRouting(handler, "mvc", enabled);
      org.springframework.http.server.reactive.ServletHttpHandlerAdapter adapter =
          mock(org.springframework.http.server.reactive.ServletHttpHandlerAdapter.class);
      ReflectionTestUtils.setField(routing, "adapter", adapter);
      routing.init(new MockFilterConfig());
      org.mockito.ArgumentCaptor<ServletConfig> initialization =
          org.mockito.ArgumentCaptor.forClass(ServletConfig.class);
      verify(adapter).init(initialization.capture());
      ServletConfig config = initialization.getValue();
      assertEquals("mvc", config.getServletName());
      assertNull(config.getInitParameter("unused"));
      assertFalse(config.getInitParameterNames().hasMoreElements());
      MockFilterChain chain = new MockFilterChain();
      MockHttpServletRequest request =
          new MockHttpServletRequest("GET", enabled ? ROLE_LIST : EXTERNAL_ME);
      routing.doFilter(request, new MockHttpServletResponse(), chain);
      assertSame(request, chain.getRequest());
      assertNull(request.getAttribute("auditRecorded"));
    }
  }

  /** 静态允许的跨域请求无需查询动态入口，取消时终止订阅并计数。 */
  @Test
  @DisplayName("TC-R41 客户端取消外部身份读取会释放上游订阅")
  void R41_cancelsRead() {
    when(identities.external(any(), any())).thenReturn(Mono.never());
    org.springframework.web.reactive.function.server.ServerRequest request =
        mock(
            org.springframework.web.reactive.function.server.ServerRequest.class,
            RETURNS_DEEP_STUBS);
    when(request.path()).thenReturn(EXTERNAL_ME);
    when(request.headers().firstHeader("Origin")).thenReturn("https://unit.example");
    org.springframework.mock.http.server.reactive.MockServerHttpRequest http =
        org.springframework.mock.http.server.reactive.MockServerHttpRequest.get(
                "https://service.example/auth/me")
            .header("Origin", "https://unit.example")
            .build();
    org.springframework.web.server.ServerWebExchange exchange =
        org.springframework.mock.web.server.MockServerWebExchange.from(http);
    when(request.exchange()).thenReturn(exchange);
    try (org.mockito.MockedStatic<
            org.springframework.http.server.reactive.ServerHttpRequestDecorator>
        nativeRequest =
            mockStatic(org.springframework.http.server.reactive.ServerHttpRequestDecorator.class)) {
      nativeRequest
          .when(
              () ->
                  org.springframework.http.server.reactive.ServerHttpRequestDecorator
                      .getNativeRequest(http))
          .thenReturn(new MockHttpServletRequest());
      Mono<?> read = ReflectionTestUtils.invokeMethod(handler, "handle", request, true);
      read.subscribe().dispose();
    }
    verifyNoInteractions(source);
    assertEquals(1, meters.get("rbac.fullpower.reactive.cancellations").counter().count());
  }

  /** 空 JSON 投影回源并重填缓存，不能作为身份使用。 */
  @Test
  @DisplayName("TC-R41 空缓存投影触发回源并记录错误")
  @SuppressWarnings("unchecked")
  void R41_refillsNullProjection() throws Exception {
    ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
    when(redis.opsForValue()).thenReturn(ops);
    when(ops.get(anyString())).thenReturn(Mono.just("empty"));
    ProtectedCacheProjection projection = mock(ProtectedCacheProjection.class);
    when(projection.encode(anyString(), eq("loaded"))).thenReturn("fresh");
    Duration ttl = Duration.ofMinutes(1);
    when(ops.set(anyString(), eq("fresh"), eq(ttl))).thenReturn(Mono.just(true));
    ReactiveRedisIdentityCache cache =
        new ReactiveRedisIdentityCache(
            true, "r39", ttl, Duration.ofSeconds(1), redis, projection, meters);
    assertEquals(
        "loaded", cache.read("me", "key", String.class, () -> Mono.just("loaded")).block());
    verify(ops).set(anyString(), eq("fresh"), eq(ttl));
    assertEquals(1, meters.get("rbac.cache.requests").tag("result", "error").counter().count());
  }
}
