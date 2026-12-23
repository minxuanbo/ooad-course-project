package com.municipal.rbaccore.r46;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.api.shared.ApiResponse;
import com.municipal.rbaccore.api.shared.error.ApiExceptionHandler;
import com.municipal.rbaccore.infrastructure.persistence.repository.JpaWriteErrors;
import com.municipal.rbaccore.infrastructure.security.ManagedAspect;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RequestContext;
import jakarta.persistence.PersistenceException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

/** 核对人员完整性异常被持久化层包装后的写入、接口及审计契约。 */
class R46IntegrityErrorTest {
  private static final String USERS = "/api/users";
  private final PersonnelDataException integrity = new PersonnelDataException();
  private final DataRetrievalFailureException failure =
      new DataRetrievalFailureException(
          "private-sql", new PersistenceException("private-field", integrity));

  /** 即使普通写失败统一按冲突处理，完整性拒绝也不可翻译为可重试的冲突。 */
  @Test
  @DisplayName("TC-R46 JPA 写入保留被多层包装的完整性异常，异常自引用安全终止")
  void R46_PreservesWrappedIntegrityError() {
    assertSame(
        integrity,
        assertThrows(
            PersonnelDataException.class,
            () ->
                JpaWriteErrors.persist(
                    "人员",
                    true,
                    () -> {
                      throw failure;
                    })));
    Throwable circular = mock(Throwable.class);
    when(circular.getCause()).thenReturn(circular);
    assertNull(PersonnelDataException.find(circular));
  }

  /** 入口鉴权已通过时，完整性异常仍必须记录为拒绝，响应只暴露稳定错误。 */
  @Test
  @DisplayName("TC-R46 包装后的人员校验失败在管理审计和接口中保留同一拒绝原因")
  void R46_ReportsDenialInAuditAndResponse() throws Throwable {
    AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
    ManagementAuthorization permissions = mock(ManagementAuthorization.class);
    AuditWriter audit = mock(AuditWriter.class);
    ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", USERS);
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, USERS);
    request.setAttribute("requestId", "r47-request");
    request.addHeader("Authorization", "Bearer fixture");
    when(auth.require("Bearer fixture")).thenReturn(new CurrentIdentity(1L, "admin", 1L));
    when(permissions.allows(1L, "GET", USERS)).thenReturn(true);
    when(point.proceed()).thenThrow(failure);
    RequestAttributes previous = RequestContextHolder.getRequestAttributes();
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    try {
      ManagedAspect aspect = new ManagedAspect(auth, permissions, audit);
      assertSame(
          failure,
          assertThrows(DataRetrievalFailureException.class, () -> aspect.authorize(point)));
      ArgumentCaptor<AuditEvent> captured = ArgumentCaptor.forClass(AuditEvent.class);
      verify(audit).record(captured.capture());
      AuditEvent event = captured.getValue();
      assertFalse(event.allowed());
      assertEquals(500, event.httpStatus());
      assertEquals(PersonnelDataException.CODE, event.reason());
      assertEquals("r47-request", event.requestId());

      RequestContext context = mock(RequestContext.class);
      when(context.requestId()).thenReturn(event.requestId());
      ResponseEntity<ApiResponse<Object>> response =
          new ApiExceptionHandler(context).unexpected(failure);
      assertEquals(event.httpStatus(), response.getStatusCode().value());
      assertEquals(
          new ApiResponse<>(event.reason(), integrity.getMessage(), null, event.requestId()),
          response.getBody());
      verify(context).error(event.reason());
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
  }
}
