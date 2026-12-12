package com.municipal.rbaccore.infrastructure.web;

import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.*;
import org.springframework.web.filter.OncePerRequestFilter;

/** 新旧链路共享请求标识与最小事件采集，不记录口令、令牌、请求体或查询串。 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 2)
@RequiredArgsConstructor
public class RequestAuditFilter extends OncePerRequestFilter {
  private final AuditWriter recorder;
  private final ClientIpResolver clientIps;

  /** 身份上下文中只传递过滤器核实的来源，不重新读取不可信转发头。 */
  public static String clientIp() {
    HttpServletRequest request = current();
    return request == null ? null : (String) request.getAttribute("auditClientIp");
  }

  /** 后台调用没有请求上下文，不能构造虚假HTTP身份。 */
  public static HttpServletRequest current() {
    RequestAttributes context = RequestContextHolder.getRequestAttributes();
    return context instanceof ServletRequestAttributes a ? a.getRequest() : null;
  }

  /** requestId沿用同一过滤器生成的关联标识。 */
  public static String requestId() {
    HttpServletRequest r = current();
    return r == null ? "" : String.valueOf(r.getAttribute("requestId"));
  }

  /** 异常响应只记录稳定错误码。 */
  public static void error(String code) {
    HttpServletRequest r = current();
    if (r != null) r.setAttribute("errorCode", code);
  }

  /** 已验证身份统一记录内部ID与工号，不另存手机号登录输入。 */
  public static void actor(Long id, String account) {
    HttpServletRequest r = current();
    if (r != null) {
      r.setAttribute("auditUserId", id);
      r.setAttribute("auditAccount", account);
    }
  }

  /** AOP已产生一次最终鉴权记录时，过滤器不得再记录同一请求的403。 */
  public static void recorded() {
    HttpServletRequest request = current();
    if (request != null) request.setAttribute("auditRecorded", true);
  }

  /** 同步与响应式身份入口共用的通用拒绝事件分类。 */
  public static String denialEvent(int status, String code) {
    if (PersonnelDataException.CODE.equals(code)) return "DATA_INTEGRITY_REJECTED";
    if (status == 401) return "UNAUTHENTICATED";
    if (status == 403) return "REQUEST_DENIED";
    return null;
  }

  /** 在最终HTTP状态产生后记录登录或未被管理切面记录的拒绝事件。 */
  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String id = UUID.randomUUID().toString();
    request.setAttribute("auditClientIp", clientIps.resolve(request));
    request.setAttribute("requestId", id);
    response.setHeader("X-Request-Id", id);
    try {
      chain.doFilter(request, response);
    } finally {
      String path = request.getRequestURI();
      int status = response.getStatus();
      boolean identity = path.startsWith("/auth/");
      boolean login =
          (path.equals("/api/auth/login") || path.equals("/auth/login"))
              && request.getMethod().equals("POST");
      Boolean decision = (Boolean) request.getAttribute("applicationAuthorizationDecision");
      Boolean check = (Boolean) request.getAttribute("permissionCheckDecision");
      Boolean outcome = decision == null ? check : decision;
      boolean invalidData = PersonnelDataException.CODE.equals(request.getAttribute("errorCode"));
      String denial = denialEvent(status, (String) request.getAttribute("errorCode"));
      boolean rejected = denial != null;
      boolean authorized = !rejected && (outcome == null ? status < 400 : outcome);
      if ((path.startsWith("/api/") || identity)
          && (login || outcome != null || rejected)
          && !Boolean.TRUE.equals(request.getAttribute("auditRecorded"))) {
        String event =
            invalidData
                ? denial
                : check != null
                ? "PERMISSION_CHECK"
                : decision != null
                ? "AUTHORIZATION"
                : login
                    ? (status < 400 ? "LOGIN_SUCCESS" : "LOGIN_FAILED")
                    : denial;
        recorder.record(
            new AuditEvent(
                (Long) request.getAttribute("auditUserId"),
                (String) request.getAttribute("auditAccount"),
                event,
                authorized,
                id,
                check != null && !rejected
                    ? (authorized ? "OK" : "PERMISSION_NOT_GRANTED")
                    : decision != null && authorized
                    ? "OK"
                    : java.util.Objects.toString(request.getAttribute("errorCode"), "OK"),
                request.getMethod(),
                path,
                status,
                java.util.Objects.toString(
                    request.getAttribute("auditAppCode"), RbacCatalog.SYSTEM_CODE),
                (String) request.getAttribute("auditClientIp")));
      }
    }
  }
}
