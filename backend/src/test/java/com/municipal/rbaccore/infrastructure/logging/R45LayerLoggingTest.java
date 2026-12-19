package com.municipal.rbaccore.infrastructure.logging;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import java.util.concurrent.atomic.AtomicBoolean;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

/** 启用调试日志也必须保持发布者的返回值、失败和取消信号。 */
class R45LayerLoggingTest {
  /** 响应式日志延迟到订阅且不吞掉失败与取消。 */
  @Test
  @DisplayName("TC-R45 响应式日志延迟到订阅且不吞掉失败与取消")
  void R45_terminalSignals() throws Exception {
    Logger log = (Logger) LoggerFactory.getLogger(LayerLoggingAspect.class);
    Level before = log.getLevel();
    try {
      log.setLevel(Level.DEBUG);
      AtomicBoolean cancelled = new AtomicBoolean();
      Mono<String> pending = Mono.<String>never().doOnCancel(() -> cancelled.set(true));
      Mono<String> observed = LayerLoggingAspect.observe("等待", pending);
      assertFalse(cancelled.get());
      observed.subscribe().dispose();
      assertTrue(cancelled.get());
      assertEquals("成功", LayerLoggingAspect.observe("读取", Mono.just("成功")).block());
      IllegalStateException error = new IllegalStateException("读取中断");
      assertSame(
          error,
          assertThrows(
              IllegalStateException.class,
              () -> LayerLoggingAspect.observe("失败", Mono.error(error)).block()));
    } finally {
      log.setLevel(before);
    }
  }

  /** 非方法签名仍按普通同步结果记录。 */
  @Test
  @DisplayName("TC-R45 非方法签名不强制转换成响应式返回值")
  void R45_otherSignature() throws Throwable {
    ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    when(point.getSignature()).thenReturn(mock(Signature.class));
    when(point.proceed()).thenReturn("同步");
    assertEquals("同步", new LayerLoggingAspect().log(point));
  }
}
