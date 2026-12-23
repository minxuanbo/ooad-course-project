package com.municipal.rbaccore.r32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.service.fullpower.domain.collaboration.RoleCatalog;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.UserRoleAssignment;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证人员实例用实际角色目录协作维护自己的直接关联。 */
class R32FullPowerUserAggregateTest {

  /** 拒绝旧快照与越权撤回，保留锁定关联时才允许合法变更。 */
  @Test
  @DisplayName("TC-R32 满血人员保留锁定项并在验证通过后才变更直接角色")
  void R32_InvalidChangeNeverPartiallyMutatesUser() {
    Department root = new Department(1L, "root", "总公司", null, Department.Type.HEADQUARTERS, false);
    Department node = new Department(2L, "department", "部门", 1L, Department.Type.DEPARTMENT, false);
    Role manager = new Role(3L, "manager", "管理员", 3, true, Set.of());
    Role locked = new Role(5L, "locked", "未向目标部门委派", null, true, Set.of());
    Role available = new Role(6L, "available", "部门已挂载角色", null, true, Set.of(),
        Role.Type.GLOBAL_CUSTOM, null, null, java.util.Map.of(2L, true));
    User actor = user(10L, node, manager);
    User person = user(11L, node, locked);
    UserRoleAssignment delegation = new UserRoleAssignment(new AuthorizationFacts(actor),
        new AuthorizationFacts(person), new OrganizationFacts(1L, List.of(root, node)), Set.of("rbac"));
    RoleCatalog catalog = mock(RoleCatalog.class);

    assertThatThrownBy(() -> person.changeRoles(new User.RoleChange(List.of(), List.of(5L)), delegation, catalog))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.USER_ROLES_CHANGED));
    verifyNoInteractions(catalog);

    Role.Selection onlyNew = new Role.Selection(Set.of(6L));
    when(catalog.select(onlyNew)).thenReturn(Set.of(available));
    when(catalog.hierarchyFor(onlyNew)).thenReturn(RoleHierarchy.empty());
    assertThatThrownBy(() -> person.changeRoles(new User.RoleChange(List.of(5L), List.of(6L)), delegation, catalog))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE));
    assertThat(person.roles()).containsExactly(locked);

    Role.Selection keepLocked = new Role.Selection(Set.of(5L, 6L));
    when(catalog.select(keepLocked)).thenReturn(Set.of(locked, available));
    when(catalog.hierarchyFor(keepLocked)).thenReturn(RoleHierarchy.empty());
    assertThat(person.changeRoles(new User.RoleChange(List.of(5L), List.of(5L, 6L)), delegation, catalog))
        .isSameAs(person);
    assertThat(person.roles()).containsExactlyInAnyOrder(locked, available);
    assertThatThrownBy(() -> person.roles().clear()).isInstanceOf(UnsupportedOperationException.class);
  }

  /** 生成归属目标部门的虚构人员。 */
  private User user(long id, Department department, Role role) {
    return new User(id, "person-" + id, "fixture", "虚构人员", null, null, department, true, Set.of(role));
  }
}
