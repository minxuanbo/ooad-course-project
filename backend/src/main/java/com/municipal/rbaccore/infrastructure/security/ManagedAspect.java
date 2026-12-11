package com.municipal.rbaccore.infrastructure.security;

import com.municipal.rbaccore.infrastructure.web.ManagementPreflight;
import com.municipal.rbaccore.infrastructure.web.RequestAuditFilter;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** 复用同次MVC入口鉴权并采集实际结果，缺少匹配结论时执行AOP门禁。 */
@Aspect
@Component
@Order(0)
@RequiredArgsConstructor
public class ManagedAspect {
  private final AuthenticationUseCase auth;
  private final ManagementAuthorization permissions;
  private final AuditWriter audit;

  /** 记录一次最终授权结果；匿名拒绝交原过滤器记录，已识别请求由本切面去重。 */
  @Around(
      "@within(com.municipal.rbaccore.service.port.security.Managed) ||"
          + " @annotation(com.municipal.rbaccore.service.port.security.Managed)")
  public Object authorize(ProceedingJoinPoint point) throws Throwable {
    HttpServletRequest request = RequestAuditFilter.current();
    if (request == null) {
      throw BusinessException.unauthorized();
    }
    String template = ManagementPreflight.requireTemplate(request);
    ManagementPreflight.Approval approval = ManagementPreflight.approval(request, template);
    Long actorId;
    String account;
    if (approval == null) {
      CurrentIdentity actor = auth.require(request.getHeader("Authorization"));
      actorId = actor.id();
      account = actor.username();
    } else {
      actorId = approval.actorId();
      account = approval.account();
    }
    int status = 200;
    boolean allowed = false;
    String reason = "OK";
    try {
      if (approval == null && !permissions.allows(actorId, request.getMethod(), template)) {
        throw BusinessException.forbidden();
      }
      allowed = true;
      Object result = point.proceed();
      if (result instanceof ResponseEntity<?> response) {
        status = response.getStatusCode().value();
        allowed = status != 401 && status != 403;
      }
      return result;
    } catch (BusinessException exception) {
      status = exception.getStatus();
      if (status == 401 || status == 403 || exception instanceof PersonnelDataException) {
        allowed = false;
      }
      reason = exception.getCode();
      throw exception;
    } catch (Throwable exception) {
      status = 500;
      PersonnelDataException data = PersonnelDataException.find(exception);
      if (data != null) allowed = false;
      reason = data == null ? "INTERNAL_ERROR" : data.getCode();
      throw exception;
    } finally {
      RequestAuditFilter.recorded();
      audit.record(
          new AuditEvent(
              actorId,
              account,
              "AUTHORIZATION",
              allowed,
              RequestAuditFilter.requestId(),
              reason,
              request.getMethod(),
              template,
              status,
              RbacCatalog.SYSTEM_CODE,
              RequestAuditFilter.clientIp()));
    }
  }
}
