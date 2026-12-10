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
   * 成功写请求在 Controller 返回后推进版本，此时业务事务已提交；读请求不改数据。
   *
   * <p>登录和退出只操作进程内会话，不改变授权事实，排除后避免每次登录清空全部用户快照。
   * 失败响应按未提交处理，不推进版本。
   */
  @Override
  public void afterCompletion(
      HttpServletRequest request,
      HttpServletResponse response,
      Object handler,
      Exception exception) {
    String method = request.getMethod();
    if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
      return;
    }
    if (response.getStatus() >= 400) {
      return;
    }
    String path = request.getRequestURI();
    if (path.endsWith("/auth/login") || path.endsWith("/auth/logout")) {
      return;
    }
    versions.bump();
  }
}
