package com.municipal.rbaccore.service.fullpower.domain.model;

import com.municipal.rbaccore.service.fullpower.domain.model.policy.AuthorizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 一个操作者对一名目标人员的当前角色维护能力。 */
public final class UserRoleAssignment {
  private final AuthorizationFacts target;
  private final Role.Delegation delegation;
  private final boolean editable;

  /** 以当前任职、有效角色和完整授权事实限定一次人员维护。 */
  public UserRoleAssignment(
      AuthorizationFacts operator,
      AuthorizationFacts target,
      OrganizationFacts organization,
      Set<String> systems) {
    this.target = target;
    User actor = operator.user();
    Long ownDepartment = actor.department().id();
    Set<Long> owners = OrganizationPolicy.scope(organization, ownDepartment).departmentIds();
    boolean global = OrganizationPolicy.global(organization, ownDepartment);
    Long targetDepartment = target.user().department().id();
    editable = owners.contains(targetDepartment) && actor.canManage(target.user(), global);
    Set<Long> permissions = AuthorizationPolicy.plannedPermissions(operator, systems).stream()
        .map(Permission::id).collect(Collectors.toUnmodifiableSet());
    delegation = new Role.Delegation(actor.level(), global && actor.canAdministerRoles(),
        permissions, systems, owners, target.ancestorIds(), targetDepartment);
  }

  /** 无法维护目标时，现有关联全部锁定。 */
  public List<Long> lockedRoleIds() {
    return target.user().roles().stream()
        .filter(role -> !editable || !canRemove(role))
        .map(Role::id)
        .sorted()
        .toList();
  }

  /** 上下文只允许用于创建它时读取的同一个人员实例。 */
  void requireEditable(User user) {
    if (target.user() != user || !editable) {
      throw denied();
    }
  }

  /** 新增要求角色启用且当前适用，角色自身核对委派与父链。 */
  boolean canAssign(Role role, RoleHierarchy additions) {
    return role.enabled()
        && role.applicable(target.user().department().id(), target.ancestorIds())
        && role.permitsDelegation(delegation, additions);
  }

  /** 已持有角色按目标当前父图核对能否撤回。 */
  boolean canRemove(Role role) {
    return role.permitsDelegation(delegation, target.hierarchy());
  }

  /** 保留统一的领域拒绝原因，HTTP 翻译属于应用边界。 */
  DomainRuleViolation denied() {
    return new DomainRuleViolation(
        DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE, "目标人员或角色不在允许的管理范围内");
  }
}
