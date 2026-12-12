package com.municipal.rbaccore.infrastructure.reactive;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import org.springframework.http.server.reactive.ServletHttpHandlerAdapter;

/** 将两个确切的 GET 交给 WebFlux 的异步 Servlet 适配器，其他请求继续 MVC。 */
public final class ReactiveIdentityRouting implements Filter {
  public static final String MANAGEMENT = "/api/me";
  public static final String EXTERNAL = "/auth/me";
  private final ServletHttpHandlerAdapter adapter;
  private final String dispatcherName;
  private final boolean externalEnabled;

  /** WebFlux 复用现有 Servlet 容器、应用上下文路径和入口端口。 */
  public ReactiveIdentityRouting(ReactiveIdentityHttp handler, String dispatcherName, boolean externalEnabled) {
    this.adapter = new ServletHttpHandlerAdapter(handler.httpHandler());
    this.dispatcherName = dispatcherName;
    this.externalEnabled = externalEnabled;
  }

  /** 适配器读取同一个默认 Servlet 的映射，向 WebFlux 交付原始应用相对路径。 */
  @Override
  public void init(FilterConfig configuration) {
    adapter.init(new ServletConfig() {
      /** 沿用现有 DispatcherServlet 注册名，解析同一个应用映射。 */
      @Override
      public String getServletName() {
        return dispatcherName;
      }

      /** 读取真实容器的注册信息。 */
      @Override
      public ServletContext getServletContext() {
        return configuration.getServletContext();
      }

      /** 适配器不需要额外 Servlet 参数。 */
      @Override
      public String getInitParameter(String name) {
        return null;
      }

      /** 没有新增 Servlet 初始化参数。 */
      @Override
      public Enumeration<String> getInitParameterNames() {
        return Collections.emptyEnumeration();
      }
    });
  }

  /** 审计过滤器已生成请求标识，响应式链独立记录最终拒绝。 */
  @Override
  public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
      throws IOException, ServletException {
    HttpServletRequest http = (HttpServletRequest) request;
    if (!matches(http, MANAGEMENT) && !(externalEnabled && matches(http, EXTERNAL))) {
      chain.doFilter(request, response);
      return;
    }
    request.setAttribute("auditRecorded", true);
    adapter.service(request, response);
  }

  /** 精确匹配已选择的 GET，预检和其他 HTTP 方法保留原处理。 */
  public static boolean matches(HttpServletRequest request, String path) {
    return "GET".equals(request.getMethod())
        && request.getRequestURI().equals(request.getContextPath() + path);
  }
}
