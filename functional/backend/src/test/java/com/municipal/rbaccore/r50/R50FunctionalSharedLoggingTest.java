package com.municipal.rbaccore.r50;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;

import com.municipal.rbaccore.infrastructure.logging.LayerLoggingAspect;
import java.util.concurrent.atomic.AtomicInteger;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

/** 只验证共用日志适配器。响应式 HTTP 端点归 FullPower 验证。 */
class R50FunctionalSharedLoggingTest {
  /** 共用日志切面关闭调试时透传发布者且不主动订阅。 */
  @Test
  @DisplayName("TC-R50 共用日志切面关闭调试时透传发布者且不主动订阅")
  void R50_sharedLogging() throws Throwable {
    Logger logger = (Logger) LoggerFactory.getLogger(LayerLoggingAspect.class);
    Level previous = logger.getLevel();
    try {
      logger.setLevel(Level.INFO);
      ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
      MethodSignature signature = mock(MethodSignature.class);
      when(point.getSignature()).thenReturn(signature);
      when(signature.getReturnType()).thenReturn(Mono.class);
      AtomicInteger subscriptions = new AtomicInteger();
      Mono<Integer> result = Mono.fromSupplier(subscriptions::incrementAndGet);
      when(point.proceed()).thenReturn(result);
      assertSame(result, new LayerLoggingAspect().log(point));
      assertEquals(0, subscriptions.get());
      assertEquals(1, result.block());
    } finally {
      logger.setLevel(previous);
    }
  }
}
