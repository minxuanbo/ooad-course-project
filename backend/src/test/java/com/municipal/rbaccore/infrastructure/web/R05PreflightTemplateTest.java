package com.municipal.rbaccore.infrastructure.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/** 入口审批绑定到真实路由及完整的操作者信息。 */
class R05PreflightTemplateTest {
  private static final String RESOURCE_PATH = "/api/resource";

  /** 受管查询占位，预检不得调用目标。 */
  @Managed
  public void resource() {
    fail("预检不得调用控制器");
  }

  /** 缺少路由或只有空白时拒绝授权。 */
  @Test
  @DisplayName("TC-R05 缺少路由或只有空白时拒绝授权")
  void R05_template() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", RESOURCE_PATH);
    assertEquals(
        401,
        assertThrows(BusinessException.class, () -> ManagementPreflight.requireTemplate(request))
            .getStatus());
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, " ");
    assertEquals(
        401,
        assertThrows(BusinessException.class, () -> ManagementPreflight.requireTemplate(request))
            .getStatus());
  }

  /** 没有账号的审计上下文不能复用审批。 */
  @Test
  @DisplayName("TC-R05 没有账号的审计上下文不能复用审批")
  void R05_approval() throws Exception {
    AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
    ManagementAuthorization authorization = mock(ManagementAuthorization.class);
    ManagementPreflight filter =
        new ManagementPreflight(
            auth, authorization, null, null, null, null, null, null, null, null, null);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", RESOURCE_PATH);
    request.addHeader("Authorization", "Bearer sample");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, RESOURCE_PATH);
    request.setAttribute("auditUserId", 1L);
    when(auth.require("Bearer sample")).thenReturn(new CurrentIdentity(1L, "reader", 2L));
    when(authorization.allows(1L, "GET", RESOURCE_PATH)).thenReturn(true);
    assertTrue(
        filter.preHandle(
            request,
            new MockHttpServletResponse(),
            new HandlerMethod(this, getClass().getMethod("resource"))));
    assertNull(ManagementPreflight.approval(request, RESOURCE_PATH));
  }
}
