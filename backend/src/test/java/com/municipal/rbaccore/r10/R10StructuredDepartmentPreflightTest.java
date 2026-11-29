package com.municipal.rbaccore.r10;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.StructuredOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对组织层级和部门维护规则。 */
class R10StructuredDepartmentPreflightTest extends StructuredOrganizationFixture {
  /** 查询预检可以只读；权限已撤销、墓碑或非可信总公司类型一律拒绝。 */
  @Test
  @DisplayName("TC-R10 结构化部门预检区分只读写入，拒绝撤权、墓碑和非可信根类型")
  void R10_checksReadWriteAndInconsistentDepartmentSnapshots() {
    Fixture f = new Fixture();
    assertDoesNotThrow(() -> f.departmentService.checkTarget(HEADER, 2L, false));
    when(f.permissions.allows(any(), any(), any())).thenReturn(false);
    assertCode("PERMISSION_DENIED", () -> f.departmentService.checkTarget(HEADER, 2L, true));
    verify(f.departments, never()).saveAndFlush(any());
    Fixture deleted = new Fixture();
    deleted.child.setDeleted(true);
    assertCode(
        "MANAGEMENT_SCOPE_DENIED", () -> deleted.departmentService.checkTarget(HEADER, 2L, false));
    Fixture untrusted = new Fixture();
    untrusted.child.setType(DepartmentType.HEADQUARTERS);
    CreateDepartmentCommand command = new CreateDepartmentCommand();
    command.setParentId(2L);
    command.setName("新部门");
    command.setType(DepartmentType.DEPARTMENT);
    assertCode(
        "DEPARTMENT_TYPE_INVALID", () -> untrusted.departmentService.create(HEADER, command));
    verify(untrusted.departments, never()).saveAndFlush(any());
  }
}
