package com.municipal.rbaccore.infrastructure.logging;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

/** 启用调试日志也必须保持发布者的返回值、失败和取消信号。 */
class R47LayerLoggingTest {
  /** 响应式日志延迟到订阅且不吞掉失败与取消。 */
  @Test
  @DisplayName("TC-R47 响应式日志延迟到订阅且不吞掉失败与取消")
  void R47_terminalSignals() throws Exception {
    Logger log = (Logger) LoggerFactory.getLogger(LayerLoggingAspect.class);
    Level before = log.getLevel();
    ListAppender<ILoggingEvent> events = new ListAppender<>();
    events.start();
    log.addAppender(events);
    try {
      log.setLevel(Level.DEBUG);
      AtomicBoolean cancelled = new AtomicBoolean();
      Mono<String> pending = Mono.<String>never().doOnCancel(() -> cancelled.set(true));
      Mono<String> observed = LayerLoggingAspect.observe("等待", pending);
      assertTrue(events.list.isEmpty());
      assertFalse(cancelled.get());
      observed.subscribe().dispose();
      assertTrue(cancelled.get());
      assertEquals("成功", LayerLoggingAspect.observe("读取", Mono.just("成功")).block());
      IllegalStateException error = new IllegalStateException("读取中断");
      assertSame(
          error,
          assertThrows(
              IllegalStateException.class,
              () -> LayerLoggingAspect.observe("查询", Mono.error(error)).block()));
      List<String> messages = events.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
      assertEquals(6, messages.size());
      assertEquals("开始 等待", messages.get(0));
      assertTrue(messages.get(1).startsWith("取消 等待 耗时"));
      assertEquals("开始 读取", messages.get(2));
      assertTrue(messages.get(3).startsWith("完成 读取 耗时"));
      assertEquals("开始 查询", messages.get(4));
      assertTrue(messages.get(5).startsWith("失败 查询 耗时"));
      assertTrue(messages.get(5).endsWith("异常类型IllegalStateException"));
    } finally {
      log.detachAppender(events);
      events.stop();
      log.setLevel(before);
    }
  }

  /** 非方法签名仍按普通同步结果记录。 */
  @Test
  @DisplayName("TC-R47 非方法签名不强制转换成响应式返回值")
  void R47_otherSignature() throws Throwable {
    ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    when(point.getSignature()).thenReturn(mock(Signature.class));
    when(point.proceed()).thenReturn("同步");
    assertEquals("同步", new LayerLoggingAspect().log(point));
  }
}
