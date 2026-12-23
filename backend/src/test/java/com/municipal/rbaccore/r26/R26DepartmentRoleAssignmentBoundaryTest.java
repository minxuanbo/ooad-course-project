package com.municipal.rbaccore.r26;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.application.support.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.role.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.RoleBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对可授角色、权限子集及目标归属。 */
class R26DepartmentRoleAssignmentBoundaryTest extends RoleBoundaryFixture {
  /** 缺失、删除、越界和目标不适用分别拒绝，来源分类不隐式提升级别。 */
  @Test
  @DisplayName("TC-R26 部门角色归属和目标祖先必须同时成立")
  void R26_domainAssignmentRequiresEveryScopeFact() {
    Role valid = role(child);
    assertTrue(RoleAssignmentPolicy.departmental(valid, 3, Set.of(2L), Set.of(1L, 2L)));
    assertFalse(RoleAssignmentPolicy.departmental(valid, 1, Set.of(2L), Set.of(2L)));
    assertFalse(
        RoleAssignmentPolicy.departmental(
            Role.custom("global", "全局", true), 3, Set.of(2L), Set.of(2L)));
    assertFalse(RoleAssignmentPolicy.departmental(role(null), 3, Set.of(2L), Set.of(2L)));
    assertFalse(
        RoleAssignmentPolicy.departmental(
            role(department(2L, 1L, true)), 3, Set.of(2L), Set.of(2L)));
    assertFalse(RoleAssignmentPolicy.departmental(valid, 3, Set.of(1L), Set.of(2L)));
    assertFalse(RoleAssignmentPolicy.departmental(valid, 3, Set.of(2L), Set.of(1L)));
    assertFalse(role(null).applicable(2L, Set.of(2L)));
    Role empty = Role.custom("empty", "空角色", true);
    assertTrue(RoleAssignmentPolicy.canAssign(empty, 5, true, Set.of(), Set.of("rbac")));
    assertFalse(
        RoleAssignmentPolicy.canAssign(
            empty.revise(null, false), 5, true, Set.of(), Set.of("rbac")));
    assertFalse(RoleAssignmentPolicy.canAssign(empty, 3, false, Set.of(), Set.of("rbac")));
  }

  /** 锁定项允许原样保留，不能由错误归属或普通员工资格撤回。 */
  @Test
  @DisplayName("TC-R26 structured陈旧部门角色锁定且不再贡献有效授权")
  void R26_structuredLockedAssociationsAndMalformedOwnership() {
    for (int variant = 0; variant < 6; variant++) {
      StructuredFixture f = new StructuredFixture();
      DepartmentEntity owner = variant == 0 ? null : entityDepartment(2L, variant == 1);
      RoleEntity assigned = entityRole(owner);
      f.target.assignRole(assigned);
      when(f.authority.snapshot(f.actor))
          .thenReturn(
              new StructuredPersonnelAuthority.AuthoritySnapshot(1L, variant == 4 ? 1 : 3, false));
      if (variant == 2) when(f.scope.allowedIds(f.actor)).thenReturn(List.of(1L));
      if (variant == 3) when(f.departments.ancestorIds(1L)).thenReturn(Set.of(1L));
      assertEquals(
          variant == 5 ? List.of() : List.of(9L), f.personnel.roles(HEADER, 2L).getLockedRoleIds());
      if (variant == 0) {
        StructuredEffectivePermissionService effective =
            new StructuredEffectivePermissionService(
                mock(ApiResourceJpaRepository.class),
                f.users,
                f.departments,
                f.permissionRows,
                () -> Set.of("rbac"),
                mock(com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog.class),
                mock(
                    com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository
                        .class));
        assertTrue(effective.applicableRoleIds(2L).isEmpty());
        TransferUserCommand move = new TransferUserCommand();
        move.setDepartmentId(1L);
        f.personnel.move(HEADER, 2L, move);
        assertTrue(f.target.getRoles().isEmpty());
      }
    }
  }
}
