package com.municipal.rbaccore.r38;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.web.HttpRequestContext;
import com.municipal.rbaccore.infrastructure.web.RequestAuditFilter;
import com.municipal.rbaccore.api.shared.error.ApiExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.web.context.request.RequestContextHolder;

/** 核对后台调用身份和异常脱敏。 */
class R38RequestAuditPrivacyTest {
  /** 后台调用没有虚假请求身份，未知异常的响应不得泄漏内部消息。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R38 后台调用没有虚假请求身份，未知异常的响应不得泄漏内部消息。")
  void R38_BackgroundCallsHaveNoRequestAndInternalErrorsNeverExposeSecrets() {
    org.springframework.web.context.request.RequestAttributes previous =
        RequestContextHolder.getRequestAttributes();
    RequestContextHolder.resetRequestAttributes();
    try {
      assertNull(RequestAuditFilter.current());
      assertEquals("", RequestAuditFilter.requestId());
      RequestAuditFilter.actor(1L, "background");
      RequestAuditFilter.error("test");
      RequestAuditFilter.recorded();
      HttpRequestContext background = new HttpRequestContext();
      background.application("application-a");
      background.authorizationDecision(false);
      background.permissionCheck(false);
      assertNull(background.operation());
      org.springframework.http.ResponseEntity<com.municipal.rbaccore.api.shared.ApiResponse<Object>>
          response =
              new ApiExceptionHandler(new HttpRequestContext())
                  .unexpected(new IllegalStateException("secret-token-and-sql"));
      assertEquals(500, response.getStatusCode().value());
      assertEquals("INTERNAL_ERROR", response.getBody().code());
      assertEquals("服务器内部错误", response.getBody().message());
      assertNull(response.getBody().data());
    } finally {
      RequestContextHolder.setRequestAttributes(previous);
    }
  }
}
