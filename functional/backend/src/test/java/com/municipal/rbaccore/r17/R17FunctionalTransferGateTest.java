package com.municipal.rbaccore.r17;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对人员调动前的授权检查。 */
class R17FunctionalTransferGateTest extends FunctionalOrganizationFixture {
  /** 缺少请求路由时拒绝人员调动预检。 */
  @Test
  @DisplayName("TC-R17 缺少请求路由时拒绝人员调动预检")
  void R17_transferGate() {
    when(requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> personnel.checkTarget(HEADER, 2L, true));
    verify(users, never()).save(any());
  }
}
