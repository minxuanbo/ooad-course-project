package com.municipal.rbaccore.r13;

import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.shared.PersonnelWriteFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 人员维护根据全局或局部范围控制目标存在性提示。 */
class R13PersonnelTargetVisibilityTest extends PersonnelWriteFixture {
  private static final String STATUS = "/api/users/{id}/status";

  /** 全局与局部操作员收到不同响应，局部身份不能试探人员是否存在。 */
  @Test
  @DisplayName("TC-R13 三策略停用不存在的人员只对全局范围返回未找到")
  void R13_onlyGlobalManagementSeesMissingEmployee() {
    when(requests.operation())
        .thenReturn(new RequestContext.Operation("PATCH", STATUS));
    List<UserManagementUseCase> services = personnelServices();
    for (UserManagementUseCase service : services) {
      assertCode("RESOURCE_NOT_FOUND", () -> service.disable(HEADER, 99L));
    }
    CurrentIdentity local = new CurrentIdentity(2L, "target", 2L);
    when(auth.require(HEADER)).thenReturn(local);
    when(structured.auth.require(HEADER)).thenReturn(local);
    for (UserManagementUseCase service : services) {
      assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.disable(HEADER, 99L));
    }
    verify(users, never()).saveAndFlush(any());
  }
}
