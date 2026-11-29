package com.municipal.rbaccore.r24;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationDepartmentResult;
import com.municipal.rbaccore.service.port.identity.ApplicationDepartmentUserResult;
import com.municipal.rbaccore.service.port.identity.ApplicationDirectoryPage;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityUseCase;
import com.municipal.rbaccore.shared.IdentityReadFixture;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证外部目录读取由实际目标部门与应用门禁决定。 */
class R24IdentityBoundaryTest extends IdentityReadFixture {
  /** 应用 API 门禁通过后，两策略都检查目标是否存在并读取实际目标的直属人员。 */
  @Test
  @DisplayName("TC-R24 两策略拒绝缺失目标，允许已授权的跨部门直属人员查询")
  void R24_DirectoryReadsExistingTargetsOutsideActorScope() {
    Fixture f = new Fixture();
    when(f.directory.department(9L))
        .thenReturn(
            Optional.of(new ApplicationDepartmentResult(9L, "foreign", "外部门", 3L, false)));
    ApplicationDirectoryPage<ApplicationDepartmentUserResult> outside =
        new ApplicationDirectoryPage<>(List.of(), 0, 1, 20);
    when(f.directory.users(9L, null, 1, 20)).thenReturn(outside);
    for (ApplicationIdentityUseCase service : List.of(f.structured, f.ddd)) {
      assertEquals(
          "IDENTITY_DEPARTMENT_NOT_FOUND",
          assertThrows(
                  BusinessException.class, () -> service.departmentUsers(HEADER, 1L, null, 1, 20))
              .getCode());
      assertEquals(outside, service.departmentUsers(HEADER, 9L, null, 1, 20));
    }
    verify(f.directory, never()).users(eq(1L), any(), anyInt(), anyInt());
    verify(f.directory, times(2)).users(9L, null, 1, 20);
  }
}
