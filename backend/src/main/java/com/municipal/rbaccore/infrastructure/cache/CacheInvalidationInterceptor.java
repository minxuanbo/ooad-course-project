package com.municipal.rbaccore.infrastructure.cache;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** 所有可能改变授权事实的写请求完成后推进共享版本，覆盖两套策略的全部入口。 */
@Component
@RequiredArgsConstructor
public class CacheInvalidationInterceptor implements HandlerInterceptor {
  private final CacheVersionStore versions;

  /**
   * 写请求在 Controller 返回后执行，此时业务事务已提交；GET/HEAD/OPTIONS 不改数据。
   *
   * <p>失败响应也推进版本：回滚不改变事实，但多推进一次只造成缓存未命中，不会留下旧授权。
   */
  @Override
  public void afterCompletion(
      HttpServletRequest request,
      HttpServletResponse response,
      Object handler,
      Exception exception) {
    String method = request.getMethod();
    if (!"GET".equals(method) && !"HEAD".equals(method) && !"OPTIONS".equals(method)) {
      versions.bump();
    }
  }
}
