package com.municipal.rbaccore.r41;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.audit.*;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.structured.audit.StructuredAuditLogService;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 全局日志读取不能仅凭菜单授权跳过组织范围。 */
class R41AuditScopeTest {
  /** 结构化审计查询在取详情前拒绝局部范围。 */
  @Test
  @DisplayName("TC-R41 结构化审计查询在取详情前拒绝局部范围")
  void R41_scope() throws Exception {
    CurrentIdentity user = new CurrentIdentity(1L, "reader", 3L);
    AuditQueryGateway logs = mock(AuditQueryGateway.class);
    StructuredAuthenticationService structured = mock(StructuredAuthenticationService.class);
    when(structured.require("header")).thenReturn(user);
    AuditLogUseCase service =
        new StructuredAuditLogService(
            structured, mock(StructuredDepartmentScopeService.class), logs);
    assertEquals(
        403,
        assertThrows(BusinessException.class, () -> service.detail("header", 1)).getStatus());
    verifyNoInteractions(logs);
  }
}
