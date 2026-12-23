package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.department.DddDepartmentRoleService;
import com.municipal.rbaccore.service.fullpower.application.department.FullPowerDepartmentRoleService;
import com.municipal.rbaccore.service.fullpower.application.department.FullPowerDepartmentService;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerDepartmentView;
import com.municipal.rbaccore.service.port.department.DepartmentRoleUseCase;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.shared.PersonnelWriteFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 配置部门角色核实目标存在以及操作人是否仍在可信根任职。 */
class R26DepartmentPolicyBoundaryTest extends PersonnelWriteFixture {
  /** 五级人员调离根部门后可读本节点，但无权编辑自身部门或维护部门角色。 */
  @Test
  @DisplayName("TC-R26 DDD 和 FullPower 配置部门角色须核实根归属及目标存在")
  void R26_departmentPolicyRequiresRootAndExistingNode() {
    DepartmentRoleUseCase ddd =
        new DddDepartmentRoleService(
            dddWrite,
            dddScope,
            dddUsers,
            mock(com.municipal.rbaccore.service.ddd.domain.repository.RoleRepository.class));
    DepartmentRoleUseCase full =
        new FullPowerDepartmentRoleService(
            fullWrite,
            fullScope,
            fullUsers,
            mock(com.municipal.rbaccore.service.fullpower.domain.repository.RoleRepository.class));
    for (DepartmentRoleUseCase service : List.of(ddd, full)) {
      assertCode("RESOURCE_NOT_FOUND", () -> service.setAvailability(HEADER, 99L, 9L, true));
    }
    operator.moveTo(child);
    when(auth.require(HEADER)).thenReturn(new CurrentIdentity(1L, "operator", 2L));
    for (DepartmentRoleUseCase service : List.of(ddd, full)) {
      assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.setAvailability(HEADER, 2L, 9L, true));
    }
    FullPowerDepartmentService service =
        new FullPowerDepartmentService(
            auth,
            fullRequests,
            fullWrite,
            fullScope,
            mock(FullPowerDepartmentView.class),
            fullDepartments,
            fullUsers);
    assertDoesNotThrow(() -> service.checkTarget(HEADER, 2L, false));
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.checkTarget(HEADER, 2L, true));
    verify(departments, never()).saveAndFlush(any());
  }
}
