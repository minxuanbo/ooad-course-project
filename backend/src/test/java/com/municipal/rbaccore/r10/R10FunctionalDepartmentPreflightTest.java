package com.municipal.rbaccore.r10;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 部门预检与新增操作核对节点类型及删除状态。 */
class R10FunctionalDepartmentPreflightTest extends FunctionalOrganizationFixture {
  /** 读取时也排除已删除节点，类型异常不能带来创建资格。 */
  @Test
  @DisplayName("TC-R10 函数式预检拒绝已删除部门，新增子节点不能借用总公司类型")
  void R10_readAndCreateCheckExistingNode() {
    assertDoesNotThrow(() -> organization.checkTarget(HEADER, 2L, false));
    child.setType(DepartmentType.HEADQUARTERS);
    assertFalse(organization.list(HEADER).getLast().getCanCreate());
    CreateDepartmentCommand create = new CreateDepartmentCommand();
    create.setName("新部门");
    create.setParentId(2L);
    create.setType(DepartmentType.DEPARTMENT);
    assertCode("DEPARTMENT_TYPE_INVALID", () -> organization.create(HEADER, create));
    child.setDeleted(true);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> organization.checkTarget(HEADER, 2L, false));
    verify(departments, never()).saveAndFlush(any());
  }
}
