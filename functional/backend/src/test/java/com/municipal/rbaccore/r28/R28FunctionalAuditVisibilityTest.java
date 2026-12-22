package com.municipal.rbaccore.r28;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.functional.audit.FunctionalAuditLogService;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import com.municipal.rbaccore.service.port.audit.AuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的范围不足时拒绝日志列表和单条详情。 */
class R28FunctionalAuditVisibilityTest extends FunctionalOrganizationFixture {
  /** 范围不足时拒绝日志列表和单条详情。 */
  @Test
  @DisplayName("TC-R28 范围不足时拒绝日志列表和单条详情")
  void R28_auditVisibility() {
    FunctionalDepartmentScopeService local = mock(FunctionalDepartmentScopeService.class);
    AuditQueryGateway gateway = mock(AuditQueryGateway.class);
    FunctionalAuditLogService service = new FunctionalAuditLogService(auth, local, gateway);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.list(HEADER, new LogQuery()));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.detail(HEADER, 9L));
    verifyNoInteractions(gateway);
  }
}
