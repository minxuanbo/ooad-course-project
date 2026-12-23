package com.municipal.rbaccore.r14;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.api.department.dto.DepartmentRenameDTO;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对部门改名请求的字段约束。 */
class R14FunctionalRenameTest extends FunctionalOrganizationFixture {
  /** 部门改名不能混入角色授权或只有半条关系。 */
  @Test
  @DisplayName("TC-R14 部门改名不能混入角色授权或只有半条关系")
  void R14_rename() {
    DepartmentRenameDTO input = new DepartmentRenameDTO();
    input.setName("  业务部 ");
    assertTrue(input.isChangeValid());
    child.rename(input.getName());
    assertEquals("业务部", child.getName());
    assertSame(root, child.getParent());
    input.setRoleAllowed(false);
    assertFalse(input.isChangeValid());
    input.setRoleId(3L);
    assertFalse(input.isChangeValid());
    input.setName(" ");
    assertFalse(input.isChangeValid());
    input.setName(null);
    assertTrue(input.isChangeValid());
    input.setRoleAllowed(null);
    assertFalse(input.isChangeValid());
    input.setRoleId(null);
    assertFalse(input.isChangeValid());
  }
}
