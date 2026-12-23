package com.municipal.rbaccore.r29;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.service.fullpower.domain.collaboration.RoleCatalog;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.UserRoleAssignment;
import com.municipal.rbaccore.shared.FullPowerDelegationFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 满血模型按人员实例和委派资格执行角色授撤。 */
class R29FullPowerDelegationBoundaryTest extends FullPowerDelegationFixture {
  /** 旧归属提供兼容资格，目标节点的显式设置优先于旧归属。 */
  private Role departmental(Department owner, Map<Long, Boolean> rules) {
    return new Role(
        6L, "LOCAL", "部门角色", null, true, Set.of(), Role.Type.DEPARTMENT_CUSTOM, owner, null, rules);
  }

  /** 只有本次操作者可管的部门集合及级别参与委派。 */
  private Role.Delegation delegation(int level, Long node, Set<Long> manageable) {
    return new Role.Delegation(level, false, Set.of(), Set.of(), manageable, Set.of(1L, 2L), node);
  }

  /** 旧归属可用时仍不能越界，已删除的部门不再提供任何依据。 */
  @Test
  @DisplayName("TC-R29 节点开放不能突破级别、范围或内置角色限制")
  void R29_observesRoleTypeManagementLevelAndDepartment() {
    Role attached = departmental(root, Map.of(1L, true));
    Role denied = departmental(root, Map.of(1L, false));
    Role.Delegation manager = delegation(3, 1L, Set.of(1L));
    Role.Delegation outside = delegation(3, 1L, Set.of());
    assertThat(base.permitsDelegation(manager, empty)).isFalse();
    assertThat(attached.permitsDelegation(manager, empty)).isTrue();
    assertThat(attached.permitsDelegation(delegation(1, 1L, Set.of(1L)), empty)).isFalse();
    assertThat(attached.permitsDelegation(outside, empty)).isFalse();
    assertThat(denied.permitsDelegation(manager, empty)).isFalse();
    assertThat(denied.permitsDelegation(delegation(3, null, Set.of(1L)), empty)).isTrue();
    assertThat(departmental(root, Map.of()).permitsDelegation(outside, empty)).isFalse();
    assertThat(departmental(removed, Map.of()).applicable(null, Set.of(2L))).isFalse();
    assertThat(attached.applicable(null, Set.of(1L))).isTrue();
  }

  /** 锁后取得的授权事实不可跨聚合复用，也不能用于普通员工自授权。 */
  @Test
  @DisplayName("TC-R29 目标实例错配、不可编辑和目录返回错号均拒绝整体替换")
  void R29_bindsEditsToTheCheckedTargetAndSelection() {
    RoleCatalog catalog = mock(RoleCatalog.class);
    User.RoleChange change = new User.RoleChange(null, List.of(6L));
    AuthorizationFacts target = new AuthorizationFacts(employee);
    UserRoleAssignment edit =
        new UserRoleAssignment(new AuthorizationFacts(actor), target, organization, Set.of());
    UserRoleAssignment self = new UserRoleAssignment(target, target, organization, Set.of());
    assertThat(
            assertThrows(DomainRuleViolation.class, () -> actor.changeRoles(change, edit, catalog))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class, () -> employee.changeRoles(change, self, catalog))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE);
    when(catalog.select(new Role.Selection(Set.of(6L)))).thenReturn(Set.of(base));
    assertThat(
            assertThrows(
                    DomainRuleViolation.class, () -> employee.changeRoles(change, edit, catalog))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_ROLE_SELECTION);
    assertThat(employee.roles()).isEmpty();
    assertThat(actor.roles()).containsExactly(base);
  }
}
