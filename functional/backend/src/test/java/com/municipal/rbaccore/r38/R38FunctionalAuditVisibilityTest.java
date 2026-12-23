package com.municipal.rbaccore.r38;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.functional.audit.FunctionalAuditLogService;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import com.municipal.rbaccore.service.port.audit.AuditQueryGateway;
import com.municipal.rbaccore.service.port.audit.LogQuery;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对日志列表与详情的可见范围。 */
class R38FunctionalAuditVisibilityTest extends FunctionalOrganizationFixture {
  /** 范围不足时拒绝日志列表和单条详情。 */
  @Test
  @DisplayName("TC-R38 范围不足时拒绝日志列表和单条详情")
  void R38_auditVisibility() {
    FunctionalDepartmentScopeService local = mock(FunctionalDepartmentScopeService.class);
    AuditQueryGateway gateway = mock(AuditQueryGateway.class);
    FunctionalAuditLogService service = new FunctionalAuditLogService(auth, local, gateway);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.list(HEADER, new LogQuery()));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.detail(HEADER, 9L));
    verifyNoInteractions(gateway);
  }
}
