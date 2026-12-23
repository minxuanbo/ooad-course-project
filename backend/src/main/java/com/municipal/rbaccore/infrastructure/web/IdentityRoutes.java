package com.municipal.rbaccore.infrastructure.web;

import jakarta.servlet.http.HttpServletRequest;

/** 身份端点分流和跨域过滤器共享精确的请求匹配条件。 */
public final class IdentityRoutes {
  public static final String EXTERNAL = "/auth/me";

  private IdentityRoutes() {}

  /** 精确匹配已选择的 GET，预检和其他 HTTP 方法保留原处理。 */
  public static boolean matches(HttpServletRequest request, String path) {
    return "GET".equals(request.getMethod())
        && request.getRequestURI().equals(request.getContextPath() + path);
  }
}
