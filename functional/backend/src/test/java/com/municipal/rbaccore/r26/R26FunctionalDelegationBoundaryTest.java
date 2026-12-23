package com.municipal.rbaccore.r26;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.PermissionAssignments.Permission;
import com.municipal.rbaccore.service.functional.core.PermissionAssignments;
import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Delegation;
import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import com.municipal.rbaccore.service.port.role.RoleType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式委派使用的角色资格和应用登记事实。 */
class R26FunctionalDelegationBoundaryTest {
  /** 任职节点开放角色不能单独赋予管理资格，缺少撤回依据也不能清空关联。 */
  @Test
  @DisplayName("TC-R26 缺少管理级别、角色资格、部门范围或撤回依据时拒绝授撤")
  void R26_rejectsInsufficientDelegationFacts() {
    RoleAccess.Scope scope = new RoleAccess.Scope(true, false, null, Map.of(8L, true));
    Delegation employee = new Delegation(1, false, 8L, Set.of(8L), Set.of(8L));
    Delegation outsider = new Delegation(3, false, 8L, Set.of(9L), Set.of(8L));
    Delegation leader = new Delegation(3, false, 8L, Set.of(8L), Set.of(8L));

    assertThat(RoleAssignments.permitsDelegation(employee, null, true, scope)).isFalse();
    assertThat(RoleAssignments.permitsDelegation(outsider, null, true, scope)).isFalse();
    assertThat(RoleAssignments.permitsDelegation(leader, null, false, scope)).isFalse();
    assertThat(RoleAssignments.permitsDelegation(leader, null, true, scope)).isTrue();
    assertThat(RoleAssignments.decide(new RoleAssignments.Proposal(
        Set.of(5L), Set.of(), leader, Map.of(), Set.of(), Set.of())))
        .isEqualTo(
            new RoleAssignments.Plan(Set.of(), Set.of(), RoleAssignments.Status.CANNOT_REVOKE));
  }

  /** 仅新增历史部门角色或非管理员委派自定义角色时需要加载部门关系。 */
  @Test
  @DisplayName("TC-R26 停用角色不能新授，管理员撤回旧角色无需读取节点挂载")
  void R26_scopeReads() {
    Delegation admin = new Delegation(5, true, 8L, Set.of(8L), Set.of(8L));
    Delegation leader = new Delegation(3, false, 8L, Set.of(8L), Set.of(8L));
    assertThat(RoleAssignments.needsScope(admin, null, RoleType.DEPARTMENT_CUSTOM, true, true)).isTrue();
    assertThat(RoleAssignments.needsScope(admin, null, RoleType.DEPARTMENT_CUSTOM, true, false)).isFalse();
    assertThat(RoleAssignments.needsScope(leader, null, RoleType.DEPARTMENT_CUSTOM, false, true)).isFalse();
    assertThat(RoleAssignments.needsScope(leader, null, RoleType.GLOBAL_CUSTOM, false, false)).isTrue();
    assertThat(RoleAssignments.needsScope(leader, 2, RoleType.SYSTEM_BUILTIN, true, true)).isFalse();
  }

  /** 停用外部应用仍允许预配置，且对应权限必须在委派人的计划授权内。 */
  @Test
  @DisplayName("TC-R26 区分停用管理端、待启用外部应用与未登记应用的授权上限")
  void R26_keepsPlannedPermissionsWithinRegisteredApplications() {
    Set<String> registered = Set.of("rbac", "course");
    List<Permission> rbac = List.of(new Permission(1L, "rbac", true, false));
    List<Permission> course = List.of(new Permission(2L, "course", true, false));
    List<Permission> unknown = List.of(new Permission(3L, "other", true, true));
    assertThat(PermissionAssignments.validReplacement(1, rbac, registered)).isFalse();
    assertThat(PermissionAssignments.validReplacement(1, course, registered)).isTrue();
    assertThat(PermissionAssignments.validReplacement(1, unknown, registered)).isFalse();
    assertThat(PermissionAssignments.withinSubset(rbac, Set.of(), registered)).isTrue();
    assertThat(PermissionAssignments.withinSubset(course, Set.of(), registered)).isFalse();
    assertThat(PermissionAssignments.withinSubset(course, Set.of(2L), registered)).isTrue();
    assertThat(PermissionAssignments.withinSubset(unknown, Set.of(3L), registered)).isFalse();
    assertThat(
            PermissionAssignments.withinSubset(
                List.of(new Permission(4L, "course", false, true)), Set.of(), registered))
        .isTrue();
  }
}
