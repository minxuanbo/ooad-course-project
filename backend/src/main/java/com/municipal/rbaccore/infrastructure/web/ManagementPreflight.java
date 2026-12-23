package com.municipal.rbaccore.infrastructure.web;

import com.municipal.rbaccore.api.audit.AuditController;
import com.municipal.rbaccore.api.department.DepartmentController;
import com.municipal.rbaccore.api.configuration.ApplicationConfigurationController;
import com.municipal.rbaccore.api.resource.ApplicationController;
import com.municipal.rbaccore.api.resource.ResourceController;
import com.municipal.rbaccore.api.role.RoleConstraintController;
import com.municipal.rbaccore.api.role.RoleController;
import com.municipal.rbaccore.api.role.RoleHierarchyController;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.api.user.UserController;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.department.DepartmentUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationUseCase;
import com.municipal.rbaccore.service.port.resource.ResourceUseCase;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.port.role.RoleHierarchyUseCase;
import com.municipal.rbaccore.service.port.role.RoleUseCase;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.Managed;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.user.UserManagementUseCase;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.NumberUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/** 管理接口在MVC解析参数前检查当前身份、匹配路由和已知目标范围。 */
@Component
@RequiredArgsConstructor
public class ManagementPreflight implements HandlerInterceptor {
  private static final String APPROVAL = ManagementPreflight.class.getName() + ".approval";

  private final AuthenticationUseCase authentication;
  private final ManagementAuthorization authorization;
  private final ManagementAccessUseCase access;
  private final ApplicationConfigurationUseCase configurations;
  private final ResourceUseCase resources;
  private final UserManagementUseCase users;
  private final DepartmentUseCase departments;
  private final RoleUseCase roles;
  private final RoleHierarchyUseCase hierarchy;
  private final RoleConstraintUseCase constraints;
  private final AuditWriter audit;

  /** 入口鉴权在同一快照读取签名与成员，真实写入另开事务并在根锁后重鉴权。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (!(handler instanceof HandlerMethod method)
        || (!method.hasMethodAnnotation(Managed.class)
            && !AnnotatedElementUtils.hasAnnotation(method.getBeanType(), Managed.class))) {
      return true;
    }
    request.removeAttribute(APPROVAL);
    String template = requireTemplate(request);
    try {
      checkTarget(request, method.getBeanType(), template);
      if (request.getAttribute("auditUserId") instanceof Long id
          && request.getAttribute("auditAccount") instanceof String account) {
        request.setAttribute(APPROVAL, new Approval(request.getMethod(), template, id, account));
      }
      return true;
    } catch (BusinessException exception) {
      recordDenial(request, template, exception);
      throw exception;
    }
  }

  /** 切面只复用原始派发中同一方法与匹配模板的入口结论。 */
  public static Approval approval(HttpServletRequest request, String template) {
    if (request.getDispatcherType() == DispatcherType.REQUEST
        && request.getAttribute(APPROVAL) instanceof Approval approval
        && approval.method().equals(request.getMethod())
        && approval.template().equals(template)) {
      return approval;
    }
    return null;
  }

  /** 鉴权使用MVC匹配的路由，缺少匹配事实时拒绝。 */
  public static String requireTemplate(HttpServletRequest request) {
    if (request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)
        instanceof String template && !template.isBlank()) {
      return template;
    }
    throw BusinessException.unauthorized();
  }

  /** 已验证主体和该次入口判定所用的HTTP操作。 */
  public record Approval(String method, String template, Long actorId, String account) {}

  /** 保留各策略已有的目标与范围规则，每条路径只进行一次入口API鉴权。 */
  private void checkTarget(HttpServletRequest request, Class<?> controller, String template) {
    String header = request.getHeader("Authorization");
    Long id = targetId(request);
    boolean write = !request.getMethod().equals("GET");
    if (ApplicationConfigurationController.class.isAssignableFrom(controller)) {
      configurations.checkTarget(header, id);
    } else if (DepartmentController.class.isAssignableFrom(controller)) {
      departments.checkTarget(header, id, write);
    } else if (UserController.class.isAssignableFrom(controller)) {
      users.checkTarget(header, id, write || template.equals("/api/users/{id}/assignable-roles"));
    } else if (RoleConstraintController.class.isAssignableFrom(controller)) {
      constraints.checkAccess(header);
    } else if (RoleHierarchyController.class.isAssignableFrom(controller)) {
      hierarchy.checkTarget(header, write);
    } else if (RoleController.class.isAssignableFrom(controller)) {
      roles.checkTarget(header, id, write);
    } else if (ResourceController.class.isAssignableFrom(controller)
        || ApplicationController.class.isAssignableFrom(controller)) {
      checkResourceTarget(request, header, template, id);
    } else if (AuditController.class.isAssignableFrom(controller)) {
      access.require(header);
    } else {
      CurrentIdentity actor = authentication.require(header);
      if (!authorization.allows(actor.id(), request.getMethod(), template)) {
        throw BusinessException.forbidden();
      }
    }
  }

  /** 资源预检本身已核对全局范围和实际API，无明确目标时只执行全局门禁。 */
  private void checkResourceTarget(
      HttpServletRequest request, String header, String template, Long id) {
    Long systemId =
        switch (template) {
          case "/api/systems/{id}", "/api/systems/{id}/registration" -> id;
          case "/api/permissions/tree", "/api/api-resources" ->
              safeId(request.getParameter("systemId"));
          default -> null;
        };
    if (systemId != null) {
      resources.checkSystemTarget(header, systemId);
    } else if (id != null
        && (template.equals("/api/permissions/{id}")
            || template.equals("/api/permissions/{id}/apis"))) {
      resources.checkPermissionTarget(header, id);
    } else if (id != null && template.equals("/api/api-resources/{id}")) {
      resources.checkApiTarget(header, id);
    } else {
      access.require(header);
    }
  }

  /** 使用Spring已匹配的路径变量，不从前端请求体读取可信目标或权限。 */
  private Long targetId(HttpServletRequest request) {
    Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
    if (variables instanceof Map<?, ?> pathVariables) {
      Object id = pathVariables.get("id");
      return id instanceof String value ? safeId(value) : null;
    }
    return null;
  }

  /** 仅合法ID参与提前范围判断，格式错误留给后续API参数校验统一返回400。 */
  private Long safeId(String value) {
    if (value == null) return null;
    try {
      long id = NumberUtils.parseNumber(value, Long.class);
      return id > 0 && id <= ApiLimits.MAX_ID ? id : null;
    } catch (NumberFormatException exception) {
      return null;
    }
  }

  /** 提前拒绝未进入Controller AOP，已识别身份仍记录一次最小判定，匿名交过滤器补记。 */
  private void recordDenial(
      HttpServletRequest request, String template, BusinessException exception) {
    Long userId = (Long) request.getAttribute("auditUserId");
    if (userId == null) return;
    RequestAuditFilter.recorded();
    audit.record(
        new AuditEvent(
            userId,
            (String) request.getAttribute("auditAccount"),
            "AUTHORIZATION",
            false,
            RequestAuditFilter.requestId(),
            exception.getCode(),
            request.getMethod(),
            template,
            exception.getStatus(),
            RbacCatalog.SYSTEM_CODE,
            RequestAuditFilter.clientIp()));
  }
}
