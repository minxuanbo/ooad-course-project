package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.shared.PersonnelWriteFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 调动时按最新归属事实排除已删除的目的部门。 */
class R18FullPowerPersonnelTransferBoundaryTest extends PersonnelWriteFixture {
  private static final String TRANSFER = "/api/users/{id}/department";

  /** 部门变为删除状态后不能把人员移入，归属和角色保持不变。 */
  @Test
  @DisplayName("TC-R18 FullPower 调动拒绝锁内发现的部门墓碑")
  void R18_transferRejectsRetiredDestination() {
    when(requests.operation())
        .thenReturn(new RequestContext.Operation("PUT", TRANSFER));
    retireTarget();
    TransferUserCommand move = new TransferUserCommand();
    move.setDepartmentId(2L);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> fullPersonnel().move(HEADER, 1L, move));
    assertSame(root, operator.getDepartment());
    assertTrue(operator.getRoles().contains(base));
    verify(users, never()).saveAndFlush(any());
  }
}
