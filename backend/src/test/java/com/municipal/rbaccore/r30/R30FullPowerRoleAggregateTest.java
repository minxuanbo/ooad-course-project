package com.municipal.rbaccore.r30;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.service.fullpower.domain.collaboration.RoleCatalog;
import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 对同一角色实例验证拒绝时保留原父边及成功后的完整状态。 */
class R30FullPowerRoleAggregateTest {
  private static final Department.Key TRUSTED_ROOT = new Department.Key(1L);

  /** 候选不可绕过配置图，自环和跨层圈都不能部分改动聚合。 */
  @Test
  @DisplayName("TC-R30 满血角色拒绝成环后可在同一实例重试并替换父边")
  void R30_RoleOwnsParentStateAcrossFailedAndSuccessfulCommands() {
    Role child = role(2L, Set.of(3L));
    Role oldParent = role(3L, Set.of());
    Role reachesChild = role(4L, Set.of(2L));
    Role safe = role(5L, Set.of());
    User admin = person(5, TRUSTED_ROOT.value());
    RoleCatalog catalog = mock(RoleCatalog.class);
    when(catalog.hierarchy()).thenReturn(
        new RoleHierarchy(Map.of(2L, child, 3L, oldParent, 4L, reachesChild, 5L, safe),
            Map.of(4L, Set.of(2L), 2L, Set.of(3L))));
    when(catalog.select(new Role.Selection(Set.of(2L)))).thenReturn(Set.of(child));
    when(catalog.select(new Role.Selection(Set.of(4L, 5L)))).thenReturn(Set.of(reachesChild, safe));
    when(catalog.select(new Role.Selection(Set.of(5L)))).thenReturn(Set.of(safe));
    when(catalog.select(new Role.Selection(Set.of(42L)))).thenReturn(Set.of());

    assertThatThrownBy(() -> child.inheritFrom(admin, TRUSTED_ROOT, List.of(2L), catalog))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.ROLE_INHERITANCE_CYCLE));
    assertThatThrownBy(() -> child.inheritFrom(admin, TRUSTED_ROOT, List.of(4L, 5L), catalog))
        .isInstanceOf(DomainRuleViolation.class);
    assertThatThrownBy(() -> child.inheritFrom(admin, TRUSTED_ROOT, List.of(42L), catalog))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.UNKNOWN_ROLE_PARENT));
    assertThat(child.parentChange().parentIds()).containsExactly(3L);

    Set<Role> indexed = Set.of(child);
    assertThat(child.inheritFrom(admin, TRUSTED_ROOT, List.of(5L), catalog)).isSameAs(child);
    assertThat(child.parentChange().parentIds()).containsExactly(5L);
    assertThat(indexed).contains(child);
  }

  /** 不具备有效五级时，角色在访问跨聚合目录前拒绝请求。 */
  @Test
  @DisplayName("TC-R30 满血角色先拒绝低级操作者再读取候选")
  void R30_RejectsOperatorBeforeCollaborating() {
    Role child = role(2L, Set.of(3L));
    RoleCatalog catalog = mock(RoleCatalog.class);
    assertThatThrownBy(() -> child.inheritFrom(person(3, TRUSTED_ROOT.value()), TRUSTED_ROOT, List.of(5L), catalog))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE));
    assertThat(child.parentChange().parentIds()).containsExactly(3L);
    assertThatThrownBy(() -> child.inheritFrom(person(5, 9L), TRUSTED_ROOT, List.of(5L), catalog))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE));
    verifyNoInteractions(catalog);
  }

  /** 创建拥有已保存父边的自定义角色。 */
  private Role role(long id, Set<Long> parents) {
    return new Role(id, "role-" + id, "测试角色", null, true, Set.of(),
        Role.Type.GLOBAL_CUSTOM, null, null, Map.of(), parents);
  }

  /** 仅通过启用的直接基础角色建立操作者级别。 */
  private User person(int level, Long departmentId) {
    Department department = new Department(
        departmentId, "operator-department", "任职部门", null, Department.Type.HEADQUARTERS, false);
    Role role = new Role(1L, "authority", "管理者", level, true, Set.of());
    return new User(8L, "operator", "fixture", "操作人", null, null, department, true, Set.of(role));
  }
}
