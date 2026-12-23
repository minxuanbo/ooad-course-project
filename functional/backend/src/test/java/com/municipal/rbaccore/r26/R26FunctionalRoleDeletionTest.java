package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.DeletionDecision;
import com.municipal.rbaccore.service.functional.core.DeletionDecision.Role;
import com.municipal.rbaccore.service.port.role.RoleType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 单独验证多项占用并存时的角色删除决策。 */
class R26FunctionalRoleDeletionTest {
  /** 部门归属已解除的自定义角色按现有引用判断。 */
  @Test
  @DisplayName("TC-R26 无归属的空自定义角色可删除，同时含部门配置和授权时先提示部门")
  void R26_prioritizeRoleReferences() {
    Role empty = new Role(RoleType.DEPARTMENT_CUSTOM, false, 0, 0, 0, 0, 0);
    Role assigned = new Role(RoleType.GLOBAL_CUSTOM, false, 1, 2, 3, 1, 1);
    assertTrue(DeletionDecision.role(empty).isEmpty());
    assertTrue(DeletionDecision.role(assigned).orElseThrow().message().contains("部门"));
  }
}
