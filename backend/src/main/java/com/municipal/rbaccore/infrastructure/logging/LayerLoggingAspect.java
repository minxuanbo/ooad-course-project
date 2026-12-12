package com.municipal.rbaccore.infrastructure.logging;

import com.municipal.rbaccore.service.port.audit.AuditWriteFailure;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** API、Service和运行适配的集中日志，只输出方法、耗时和异常类型。 */
@Aspect
@Component
public class LayerLoggingAspect {
  private static final Logger LOG = LoggerFactory.getLogger(LayerLoggingAspect.class);

  /** 通用日志跳过逐字段加解密，审计过滤器仍记录完整性拒绝。 */
  @Around(
      "within(com.municipal.rbaccore.api..*) || (within(com.municipal.rbaccore.service..*) &&"
          + " !within(com.municipal.rbaccore.service.port..*)) ||"
          + " (within(com.municipal.rbaccore.infrastructure..*) &&"
          + " !within(com.municipal.rbaccore.infrastructure.logging.LayerLoggingAspect) &&"
          + " !within(com.municipal.rbaccore.infrastructure.persistence.protection..*) &&"
          + " !within(com.municipal.rbaccore.infrastructure.persistence.entity..*) &&"
          + " !within(com.municipal.rbaccore.infrastructure.web.RequestAuditFilter))")
  public Object log(ProceedingJoinPoint point) throws Throwable {
    long start = System.nanoTime();
    String method =
        point.getSignature().getDeclaringTypeName() + "." + point.getSignature().getName();
    if (point.getSignature() instanceof MethodSignature signature
        && Mono.class.isAssignableFrom(signature.getReturnType())) {
      return observe(method, (Mono<?>) point.proceed());
    }
    LOG.debug("开始 {}", method);
    try {
      Object result = point.proceed();
      LOG.debug("完成 {} 耗时{}微秒", method, (System.nanoTime() - start) / 1000);
      return result;
    } catch (Throwable exception) {
      LOG.debug(
          "失败 {} 耗时{}微秒 异常类型{}",
          method,
          (System.nanoTime() - start) / 1000,
          exception.getClass().getSimpleName());
      throw exception;
    }
  }

  /** 异步适配器与应用用例统一在订阅时记录开始，在终止时记录耗时和异常类型。 */
  public static <T> Mono<T> observe(String method, Mono<T> result) {
    if (!LOG.isDebugEnabled()) return result;
    return Mono.defer(() -> {
      long start = System.nanoTime();
      LOG.debug("开始 {}", method);
      return result
          .doOnSuccess(value -> LOG.debug("完成 {} 耗时{}微秒", method, (System.nanoTime() - start) / 1000))
          .doOnError(error -> LOG.debug("失败 {} 耗时{}微秒 异常类型{}",
              method, (System.nanoTime() - start) / 1000, error.getClass().getSimpleName()))
          .doOnCancel(() -> LOG.debug("取消 {} 耗时{}微秒", method, (System.nanoTime() - start) / 1000));
    });
  }

  /** 鉴权日志存储故障由唯一集中入口报告，不包含任何业务记录内容。 */
  @EventListener
  public void writeFailure(AuditWriteFailure failure) {
    LOG.warn("最小鉴权日志写入失败，异常类型{}", failure.exceptionType());
  }
}
