package com.municipal.rbaccore.r24;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.shared.IdentityReadFixture;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证外部目录读取由实际目标部门与应用门禁决定。 */
class R24IdentityBoundaryTest extends IdentityReadFixture {
  /** 两策略都必须区分越界已存在与范围内却读取不到的目录。 */
  @Test
  @DisplayName("TC-R24 两策略范围内目录缺失返回404，越界已存在返回403")
  void R24_DirectoryReadInconsistencyFailsClosed() {
    Fixture f = new Fixture();
    for (ApplicationIdentityUseCase service : List.of(f.structured, f.ddd)) {
      assertEquals(
          "IDENTITY_DEPARTMENT_NOT_FOUND",
          assertThrows(
                  BusinessException.class, () -> service.departmentUsers(HEADER, 1L, null, 1, 20))
              .getCode());
      when(f.directory.department(9L))
          .thenReturn(
              Optional.of(new ApplicationDepartmentResult(9L, "foreign", "外部门", null, false)));
      assertEquals(
          "MANAGEMENT_SCOPE_DENIED",
          assertThrows(
                  BusinessException.class, () -> service.departmentUsers(HEADER, 9L, null, 1, 20))
              .getCode());
    }
    verify(f.directory, never()).users(any(), any(), anyInt(), anyInt());
  }
}
