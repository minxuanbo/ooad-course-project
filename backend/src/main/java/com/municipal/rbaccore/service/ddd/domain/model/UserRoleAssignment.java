package com.municipal.rbaccore.service.ddd.domain.model;

import com.municipal.rbaccore.service.ddd.domain.model.policy.AuthorizationPolicy;
import com.municipal.rbaccore.service.ddd.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.ddd.domain.model.policy.RoleAssignmentPolicy;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 一个操作者对一名目标人员的当前角色维护能力。 */
public final class UserRoleAssignment {
  private final AuthorizationFacts target;
  private final Set<String> systems;
  private final Set<Long> owners;
  private final Set<Long> allowedPermissions;
  private final int level;
  private final boolean administrator;
  private final boolean editable;

  /** 根据组织和授权事实确定本次关系变更可使用的权限子集。 */
  public UserRoleAssignment(
      AuthorizationFacts operator,
      AuthorizationFacts target,
      OrganizationFacts organization,
      Set<String> systems) {
    this.target = target;
    this.systems = Set.copyOf(systems);
    User actor = operator.user();
    Long ownDepartment = actor.department().id();
    owners = OrganizationPolicy.scope(organization, ownDepartment).departmentIds();
    boolean global = OrganizationPolicy.global(organization, ownDepartment);
    level = actor.level();
    administrator = global && level == Role.ADMIN_LEVEL;
    editable =
        owners.contains(target.user().department().id())
            && RoleAssignmentPolicy.canManage(actor, global, target.user());
    allowedPermissions =
        AuthorizationPolicy.plannedPermissions(operator, this.systems).stream()
            .map(Permission::id)
            .collect(Collectors.toUnmodifiableSet());
  }

  /** 无法维护目标时，现有关联全部锁定。 */
  public List<Long> lockedRoleIds() {
    return target.user().roles().stream()
        .filter(role -> !editable || !canRemove(role))
        .map(Role::id)
        .sorted()
        .toList();
  }

  /** 人员保护和当前组织范围须在解析所选角色前成立。 */
  public void requireEditable() {
    if (!editable) {
      throw denied();
    }
  }

  /** 整体保存前确认目标角色仍与操作者读取时一致。 */
  public void requireCurrentRoles(Set<Long> expectedIds) {
    Set<Long> currentIds = target.user().roles().stream().map(Role::id).collect(Collectors.toSet());
    if (!currentIds.equals(expectedIds)) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.USER_ROLES_CHANGED, "角色已被其他操作修改，请重新读取后再保存");
    }
  }

  /** 只验证实际增删，锁定的原有关联可原样保留。 */
  public User replaceWith(Set<Role> selected, List<Long> requestedIds, RoleHierarchy additions) {
    requireEditable();
    Set<Long> requested = Set.copyOf(requestedIds);
    Set<Long> resolved = selected.stream().map(Role::id).collect(Collectors.toSet());
    if (resolved.size() != selected.size()
        || resolved.size() != requestedIds.size()
        || !resolved.equals(requested)) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_ROLE_SELECTION, "存在未知的角色ID");
    }
    Set<Role> existing = target.user().roles();
    Set<Long> existingIds = existing.stream().map(Role::id).collect(Collectors.toSet());
    boolean allowedAdditions =
        selected.stream()
            .filter(role -> !existingIds.contains(role.id()))
            .allMatch(role -> canAssign(role, additions));
    boolean allowedRemovals =
        existing.stream().filter(role -> !requested.contains(role.id())).allMatch(this::canRemove);
    if (!allowedAdditions || !allowedRemovals) {
      throw denied();
    }
    return target.user().replaceRoles(selected);
  }

  /** 新增关联同时要求角色可用，并受到授予级别和完整权限子集限制。 */
  private boolean canAssign(Role role, RoleHierarchy additions) {
    return role.enabled()
        && role.applicable(target.user().department().id(), target.ancestorIds())
        && canRemove(role, additions);
  }

  /** 锁定标记和保存的撤权分支使用同一资格。 */
  private boolean canRemove(Role role) {
    return canRemove(role, target.hierarchy());
  }

  /** 新角色沿请求的父图核对，已持有的角色沿目标快照核对。 */
  private boolean canRemove(Role role, RoleHierarchy hierarchy) {
    return RoleAssignmentPolicy.canRemove(
            role,
            level,
            administrator,
            allowedPermissions,
            systems,
            owners,
            target.ancestorIds(),
            target.user().department().id())
        && hierarchy.withinPermissionSubset(role, allowedPermissions, systems);
  }

  /** 保留统一的管理范围拒绝，应用层负责协议翻译。 */
  private DomainRuleViolation denied() {
    return new DomainRuleViolation(
        DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE, "目标人员或角色不在允许的管理范围内");
  }
}
