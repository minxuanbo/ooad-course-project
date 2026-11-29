package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.support.DddRequestAccess;
import com.municipal.rbaccore.service.ddd.application.support.DddWrite;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.MaintenanceProtection;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对事务边界、约束翻译和字段映射。 */
class R37WriteProtocolBoundaryTest {
  /** 可执行回调的领域错误应沿既有HTTP语义翻译，不执行成功后的维护者检查。 */
  @Test
  @DisplayName("TC-R37 写协议翻译人员拒绝与非法层级，失败不执行成功后置条件")
  void R37_domainCallbackFailuresRetainMeaning() {
    MaintenanceProtection maintenance = mock(MaintenanceProtection.class);
    DddRequestAccess requests = mock(DddRequestAccess.class);
    when(requests.require("Bearer test")).thenReturn(new CurrentIdentity(1L, "admin", 1L));
    DddWrite writes = new DddWrite(maintenance, requests, mock(ManagementAccessUseCase.class));
    for (DomainRuleViolation.Rule rule :
        List.of(
            DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE, DomainRuleViolation.Rule.INVALID_CHILD)) {
      BusinessException failure =
          assertThrows(
              BusinessException.class,
              () ->
                  writes.scoped(
                      "Bearer test",
                      actor -> {
                        assertEquals(1L, actor.id());
                        throw new DomainRuleViolation(rule, "已翻译的领域说明");
                      }));
      assertEquals(
          rule == DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE ? 403 : 400, failure.getStatus());
      assertEquals(
          rule == DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE
              ? "MANAGEMENT_SCOPE_DENIED"
              : "DEPARTMENT_TYPE_INVALID",
          failure.getCode());
    }
    verify(maintenance, never()).retainOne();
  }
}
