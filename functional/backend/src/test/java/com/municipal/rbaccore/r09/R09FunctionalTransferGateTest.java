package com.municipal.rbaccore.r09;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的缺少请求路由时拒绝人员调动预检。 */
class R09FunctionalTransferGateTest extends FunctionalOrganizationFixture {
  /** 缺少请求路由时拒绝人员调动预检。 */
  @Test
  @DisplayName("TC-R09 缺少请求路由时拒绝人员调动预检")
  void R09_transferGate() {
    when(requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> personnel.checkTarget(HEADER, 2L, true));
    verify(users, never()).save(any());
  }
}
