package com.municipal.rbaccore.r14;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.api.department.dto.DepartmentRenameDTO;
import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.shared.PersonnelWriteFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 部门补丁、角色配置和墓碑保存的独立边界。 */
class R14DepartmentMutationBoundaryTest extends PersonnelWriteFixture {
  /** 补丁允许有效改名或完整角色设置，禁止混用及半条设置。 */
  @Test
  @DisplayName("TC-R14 部门名称与角色设置互斥且角色设置必须完整")
  void R14_departmentPatchHasOneCompleteChange() {
    DepartmentRenameDTO dto = new DepartmentRenameDTO();
    assertFalse(dto.isChangeValid());
    dto.setName("  ");
    assertFalse(dto.isChangeValid());
    dto.setName(" 财务 ");
    assertEquals("财务", dto.getName());
    assertTrue(dto.isChangeValid());
    dto.setRoleAllowed(false);
    assertFalse(dto.isChangeValid());
    dto.setRoleId(9L);
    assertFalse(dto.isChangeValid());
    dto.setName(null);
    assertTrue(dto.isChangeValid());
    dto.setRoleAllowed(null);
    assertFalse(dto.isChangeValid());
  }

  /** 将同一部门的墓碑重复保存，不再执行关系清理。 */
  @Test
  @DisplayName("TC-R14 DDD 和 FullPower 保存部门只在首次删除时清理角色配置")
  void R14_cleanRoleRulesOnlyOnRetirement() {
    when(departments.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    Department retired = new Department(2L, "d2", "部门2", 1L, Department.Type.DEPARTMENT, true);
    assertTrue(dddDepartments.save(retired).deleted());
    assertTrue(dddDepartments.save(retired).deleted());
    verify(departments).deleteRoleRules(2L);

    child.setDeleted(false);
    com.municipal.rbaccore.service.fullpower.domain.model.Department fullRetired =
        new com.municipal.rbaccore.service.fullpower.domain.model.Department(
            2L,
            "d2",
            "部门2",
            1L,
            com.municipal.rbaccore.service.fullpower.domain.model.Department.Type.DEPARTMENT,
            true);
    assertTrue(fullDepartments.save(fullRetired).deleted());
    assertTrue(fullDepartments.save(fullRetired).deleted());
    verify(departments, times(2)).deleteRoleRules(2L);
  }
}
