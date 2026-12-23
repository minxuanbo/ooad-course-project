package com.municipal.rbaccore.r33;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.security.ManagedAspect;
import com.municipal.rbaccore.infrastructure.web.ManagementPreflight;
import com.municipal.rbaccore.infrastructure.web.RequestAuditFilter;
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
import com.municipal.rbaccore.service.port.user.UserManagementUseCase;
import jakarta.servlet.DispatcherType;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/** 区分访问控制结果与业务执行结果，验证切面及入口衔接。 */
class R33ManagedAuditTest {
  private static final String DEPARTMENTS = "/api/departments";
  private static final String ROLES = "/api/roles";

  /** 切面复用本次入口的主体和实际路由结论，只产生一条真实结果。 */
  @Test
  @DisplayName("TC-R33 MVC入口与切面共用一次入口读取并保留锁后范围拒绝")
  void R33_ReusesMatchedEntryAndAuditsFinalDenialOnce() throws Throwable {
    AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
    ManagementAuthorization permissions = mock(ManagementAuthorization.class);
    AuditWriter audit = mock(AuditWriter.class);
    ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    HandlerMethod handler =
        new HandlerMethod(new ManagedMethodFixture(), ManagedMethodFixture.class.getMethod("read"));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ROLES);
    request.addHeader("Authorization", "Bearer test");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, ROLES);
    request.setAttribute("requestId", "entry-test");
    when(auth.require("Bearer test"))
        .thenAnswer(
            call -> {
              RequestAuditFilter.actor(1L, "admin");
              return new CurrentIdentity(1L, "admin", 1L);
            });
    when(permissions.allows(1L, "GET", ROLES)).thenReturn(true);
    when(point.proceed()).thenThrow(BusinessException.scopeDenied());
    ManagementPreflight preflight = preflight(auth, permissions, audit);
    RequestAttributes previous = RequestContextHolder.getRequestAttributes();
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    try {
      assertTrue(preflight.preHandle(request, new MockHttpServletResponse(), handler));
      assertEquals(
          403,
          assertThrows(BusinessException.class,
              () -> new ManagedAspect(auth, permissions, audit).authorize(point)).getStatus());
      verify(auth).require("Bearer test");
      verify(permissions).allows(1L, "GET", ROLES);
      verify(point).proceed();
      ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
      verify(audit).record(event.capture());
      assertFalse(event.getValue().allowed());
      assertEquals("MANAGEMENT_SCOPE_DENIED", event.getValue().reason());
      assertEquals("entry-test", event.getValue().requestId());
      assertEquals(1L, event.getValue().userId());
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
  }

  /** 请求方法、匹配模板或派发改变后，切面必须重新校验实际路由。 */
  @ParameterizedTest
  @ValueSource(strings = {"method", "template", "dispatch"})
  @DisplayName("TC-R33 实际方法或模板不匹配及错误派发均不复用入口授权")
  void R33_ChangedOperationRechecksAccess(String input) throws Throwable {
    AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
    ManagementAuthorization permissions = mock(ManagementAuthorization.class);
    AuditWriter audit = mock(AuditWriter.class);
    ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    HandlerMethod handler =
        new HandlerMethod(new ManagedMethodFixture(), ManagedMethodFixture.class.getMethod("read"));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ROLES);
    request.addHeader("Authorization", "Bearer test");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, ROLES);
    when(auth.require("Bearer test"))
        .thenAnswer(
            call -> {
              RequestAuditFilter.actor(1L, "admin");
              return new CurrentIdentity(1L, "admin", 1L);
            });
    when(permissions.allows(1L, "GET", ROLES)).thenReturn(true, false);
    RequestAttributes previous = RequestContextHolder.getRequestAttributes();
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    try {
      assertTrue(preflight(auth, permissions, audit)
          .preHandle(request, new MockHttpServletResponse(), handler));
      if (input.equals("method")) request.setMethod("POST");
      if (input.equals("template")) {
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, DEPARTMENTS);
      }
      if (input.equals("dispatch")) request.setDispatcherType(DispatcherType.ERROR);
      assertEquals(
          403,
          assertThrows(BusinessException.class,
              () -> new ManagedAspect(auth, permissions, audit).authorize(point)).getStatus());
      verify(auth, times(2)).require("Bearer test");
      verify(permissions, times(input.equals("dispatch") ? 2 : 1))
          .allows(
              1L,
              request.getMethod(),
              (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
      verifyNoInteractions(point);
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
  }

  /** 仅模拟授权依赖，入口选择与切面使用生产代码。 */
  private ManagementPreflight preflight(
      AuthenticationUseCase auth, ManagementAuthorization permissions, AuditWriter audit) {
    return new ManagementPreflight(
        auth,
        permissions,
        mock(ManagementAccessUseCase.class),
        mock(ApplicationConfigurationUseCase.class),
        mock(ResourceUseCase.class),
        mock(UserManagementUseCase.class),
        mock(DepartmentUseCase.class),
        mock(RoleUseCase.class),
        mock(RoleHierarchyUseCase.class),
        mock(RoleConstraintUseCase.class),
        audit);
  }

  /** 只在方法级标记管理的服务端处理器。 */
  static class ManagedMethodFixture {
    /** 提供MVC可识别的管理方法。 */
    @Managed
    public void read() {}
  }

  /** 无HTTP上下文时不能绕开门禁调用控制器，也不能虚构日志主体。 */
  @Test
  @DisplayName("TC-R33 无请求上下文拒绝，401业务拒绝不能记作允许")
  void R33_MissingRequestAndUnauthorizedBusinessRemainDenied() throws Throwable {
    org.springframework.web.context.request.RequestAttributes previous = RequestContextHolder.getRequestAttributes();
    RequestContextHolder.resetRequestAttributes();
    try {
      AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
      ManagementAuthorization permissions = mock(ManagementAuthorization.class);
      AuditWriter audit = mock(AuditWriter.class);
      ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
      assertEquals(401, assertThrows(BusinessException.class,
          () -> new ManagedAspect(auth, permissions, audit).authorize(point)).getStatus());
      verifyNoInteractions(auth, permissions, audit, point);
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
    assertFalse(invoke(401, true).allowed());
  }

  /** 显式响应状态和未预期故障都保留授权与业务结果两个维度。 */
  @Test
  @DisplayName("TC-R33 显式401/403响应和内部异常留下准确最终状态")
  void R33_ResponseAndUnexpectedFailureAreAudited() throws Throwable {
    for (int status : new int[] {200, 401, 403, 500}) {
      AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
      ManagementAuthorization permissions = mock(ManagementAuthorization.class);
      AuditWriter audit = mock(AuditWriter.class);
      ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
      MockHttpServletRequest request = new MockHttpServletRequest("GET", ROLES);
      request.addHeader("Authorization", "Bearer test");
      request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, ROLES);
      when(auth.require("Bearer test")).thenReturn(new CurrentIdentity(1L, "admin", 1L));
      when(permissions.allows(1L, "GET", ROLES)).thenReturn(true);
      org.springframework.http.ResponseEntity<Void> response = org.springframework.http.ResponseEntity.status(status).build();
      IllegalStateException failure = new IllegalStateException("internal-secret");
      if (status == 500) when(point.proceed()).thenThrow(failure);
      else when(point.proceed()).thenReturn(response);
      org.springframework.web.context.request.RequestAttributes previous = RequestContextHolder.getRequestAttributes();
      RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
      try {
        ManagedAspect aspect = new ManagedAspect(auth, permissions, audit);
        if (status == 500) assertSame(failure, assertThrows(IllegalStateException.class, () -> aspect.authorize(point)));
        else assertSame(response, aspect.authorize(point));
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertEquals(status, event.getValue().httpStatus());
        assertEquals(status != 401 && status != 403, event.getValue().allowed());
        assertEquals(status == 500 ? "INTERNAL_ERROR" : "OK", event.getValue().reason());
        assertFalse(event.getValue().reason().contains("secret"));
      } finally {
        RequestContextHolder.setRequestAttributes(previous);
      }
    }
  }

  /** 访问获准后的参数/资源/冲突/内部故障不能被记为权限拒绝。 */
  @ParameterizedTest
  @ValueSource(ints = {400, 404, 409, 500})
  @DisplayName("TC-R33 鉴权允许与后续业务错误分别记录")
  void R33_BusinessFailureRetainsAllowedDecision(int status) throws Throwable {
    AuditEvent event = invoke(status, true);
    assertTrue(event.allowed(), "业务失败不能冒充鉴权拒绝");
    assertEquals(status, event.httpStatus());
    assertEquals("BUSINESS_ERROR", event.reason());
    assertEquals(ROLES, event.requestPath());
    assertEquals("request-test", event.requestId());
  }

  /** 人员/系统范围拒绝也属于安全拒绝，不能因入口API通过而记为允许。 */
  @Test
  @DisplayName("TC-R33 业务范围拒绝仍记为鉴权拒绝")
  void R33_ScopeFailureRemainsDenied() throws Throwable {
    assertFalse(invoke(403, true).allowed());
  }

  /** API未获准时不得执行业务，拒绝记录只产生一次。 */
  @Test
  @DisplayName("TC-R33 API权限拒绝不执行业务且只采集一次")
  void R33_PermissionFailureDoesNotExecuteBusiness() throws Throwable {
    assertFalse(invoke(403, false).allowed());
  }

  /** 使用真实请求上下文和切面，替身只提供其依赖端口的已知输入。 */
  private AuditEvent invoke(int status, boolean permitted) throws Throwable {
    AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
    ManagementAuthorization permissions = mock(ManagementAuthorization.class);
    AuditWriter audit = mock(AuditWriter.class);
    ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ROLES);
    request.addHeader("Authorization", "Bearer test");
    request.setAttribute("requestId", "request-test");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, ROLES);
    when(auth.require("Bearer test")).thenReturn(new CurrentIdentity(1L, "admin", 1L));
    when(permissions.allows(1L, "GET", ROLES)).thenReturn(permitted);
    when(point.proceed()).thenThrow(new BusinessException(status, "BUSINESS_ERROR", "测试业务错误"));
    org.springframework.web.context.request.RequestAttributes previous =
        RequestContextHolder.getRequestAttributes();
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    try {
      assertThrows(
          BusinessException.class,
          () -> new ManagedAspect(auth, permissions, audit).authorize(point));
      if (!permitted) verify(point, never()).proceed();
      ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
      verify(audit, times(1)).record(event.capture());
      assertTrue((Boolean) request.getAttribute("auditRecorded"));
      return event.getValue();
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
  }
}
