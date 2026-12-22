package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 验证函数式工程的父角色停用后其额外权限不再阻止下级角色的撤回。 */
class R15FunctionalInheritedDelegationTest extends FunctionalOrganizationFixture {
  /** 父角色停用后其额外权限不再阻止下级角色的撤回。 */
  @Test
  @DisplayName("TC-R15 父角色停用后其额外权限不再阻止下级角色的撤回")
  void R15_inheritedDelegation() {
    RoleEntity assigned = new RoleEntity("member", "成员");
    RoleEntity parent = new RoleEntity("parent", "父角色");
    ReflectionTestUtils.setField(assigned, "id", 10L);
    ReflectionTestUtils.setField(parent, "id", 11L);
    ApplicationSystemEntity system = new ApplicationSystemEntity("rbac", "权限");
    PermissionEntity outside = new PermissionEntity(system, "extra", "额外操作", PermissionType.BUTTON);
    ReflectionTestUtils.setField(outside, "id", 12L);
    parent.grantPermission(outside);
    assigned.replaceParents(List.of(parent));
    target.assignRole(assigned);
    assertEquals(List.of(10L), personnel.roles(HEADER, 2L).getLockedRoleIds());
    parent.setEnabled(false);
    assertTrue(personnel.roles(HEADER, 2L).getLockedRoleIds().isEmpty());
  }
}
