package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.functional.core.PermissionAssignments.Permission;
import com.municipal.rbaccore.service.port.role.RoleType;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** 根据锁后的角色、部门和权限事实生成不可拆分的授撤计划。 */
public final class RoleAssignments {
  private RoleAssignments() {}

  /** 变化角色的直接事实及启用父链权限。拒绝时允许保留截至首项越权的证据。 */
  public record Role(Integer level, boolean custom, RoleAccess.Scope scope, Set<Permission> permissions) {
    /** 深层元素为不可变权限值，集合与事务中的数据源隔离。 */
    public Role {
      permissions = Set.copyOf(permissions);
    }
  }

  /** 锁后读取的操作人级别、权限范围及目标部门事实。 */
  public record Delegation(int actorLevel, boolean administrator, Long department,
                           Set<Long> manageable, Set<Long> ancestors,
                           Set<Long> ownPermissions, Set<String> applications) {
    /** 事务里的可管理部门和祖先集合只用于本次决策。 */
    public Delegation {
      manageable = Set.copyOf(manageable);
      ancestors = Set.copyOf(ancestors);
      ownPermissions = Set.copyOf(ownPermissions);
      applications = Set.copyOf(applications);
    }
  }

  /** 基础角色受原有级别限制，自定义角色依据管理员资格或部门挂载。 */
  public static boolean permitsDelegation(
      Delegation context, Integer roleLevel, boolean custom, RoleAccess.Scope scope) {
    if (roleLevel != null) {
      return roleLevel <= context.actorLevel();
    }
    if (context.administrator()) {
      return true;
    }
    if (!custom || context.actorLevel() < 2) {
      return false;
    }
    Boolean explicit = scope.departmentRules().get(context.department());
    return explicit != null
        ? explicit && context.manageable().contains(context.department())
        : RoleAccess.legacyApplies(scope, context.ancestors())
            && context.manageable().contains(scope.legacyOwner());
  }

  /** 区分操作方向，撤回无需角色处于启用状态。 */
  public enum Action {
    ASSIGN,
    REVOKE
  }

  /** 拒绝原因用于内部判定，外层仍按原有协议返回错误。 */
  public enum Reason {
    UNKNOWN_ROLE,
    DISABLED,
    NOT_APPLICABLE,
    DELEGATION_DENIED,
    PERMISSION_LIMIT
  }

  /** 保留触发拒绝的角色、操作方向和具体规则。 */
  public record Rejection(Long roleId, Action action, Reason reason) {}

  /** 保存前的不可变实际差量。 */
  public record Plan(Set<Long> added, Set<Long> removed, Optional<Rejection> rejection) {
    /** 返回的集合不能由事务外壳改写。 */
    public Plan {
      added = Set.copyOf(added);
      removed = Set.copyOf(removed);
    }
  }

  /** 没有提交预期快照时维持既有无版本整组替换语义。 */
  public static boolean stale(Set<Long> current, Set<Long> expected) {
    return expected != null && !current.equals(expected);
  }

  /** 保留项由当前集合证明存在，只有变化项需要角色明细。 */
  public record Proposal(Set<Long> current, Set<Long> proposed, Delegation delegation, Map<Long, Role> roles) {
    /** 冻结操作人、关联和应用目录，计划不能随输入变化。 */
    public Proposal {
      current = Set.copyOf(current);
      proposed = Set.copyOf(proposed);
      roles = Map.copyOf(roles);
    }
  }

  /** 停用项不能新授。其余角色仅在检查旧归属或非管理员的委派范围时读取部门配置。 */
  public static boolean needsScope(
      Delegation actor, Integer level, RoleType type, boolean enabled, Action action) {
    if (action == Action.ASSIGN && !enabled) {
      return false;
    }
    return (action == Action.ASSIGN && type == RoleType.DEPARTMENT_CUSTOM)
        || (level == null && !actor.administrator());
  }

  /** 先判断是否可委派，外层据此决定是否读取父链。 */
  public static Optional<Reason> delegationFailure(
      Delegation actor, Integer level, boolean custom, RoleAccess.Scope scope, Action action) {
    if (action == Action.ASSIGN) {
      if (!scope.enabled()) {
        return Optional.of(Reason.DISABLED);
      }
      if (!RoleAccess.applicable(scope, actor.department(), actor.ancestors())) {
        return Optional.of(Reason.NOT_APPLICABLE);
      }
    }
    return permitsDelegation(actor, level, custom, scope)
        ? Optional.empty() : Optional.of(Reason.DELEGATION_DENIED);
  }

  /** 新增、撤回和列表锁定提示共用同一套资格与计划权限检查。 */
  public static Optional<Reason> failure(Delegation actor, Role role, Action action) {
    if (role == null) {
      return Optional.of(Reason.UNKNOWN_ROLE);
    }
    return delegationFailure(actor, role.level(), role.custom(), role.scope(), action)
        .or(() -> PermissionAssignments.withinSubset(
            role.permissions(), actor.ownPermissions(), actor.applications())
                ? Optional.empty() : Optional.of(Reason.PERMISSION_LIMIT));
  }

  /** 未知新增角色优先，其次是新增和撤回资格。同组按编号返回第一个拒绝。 */
  public static Plan decide(Proposal proposal) {
    Set<Long> added = difference(proposal.proposed(), proposal.current());
    Set<Long> removed = difference(proposal.current(), proposal.proposed());
    Optional<Rejection> rejection = added.stream().filter(id -> !proposal.roles().containsKey(id))
        .min(Long::compareTo).map(id -> new Rejection(id, Action.ASSIGN, Reason.UNKNOWN_ROLE))
        .or(() -> firstFailure(proposal, added, Action.ASSIGN))
        .or(() -> firstFailure(proposal, removed, Action.REVOKE));
    return rejection.isPresent()
        ? new Plan(Set.of(), Set.of(), rejection)
        : new Plan(added, removed, Optional.empty());
  }

  /** 扫描到拒绝项即停止，不生成可部分执行的差量。 */
  private static Optional<Rejection> firstFailure(Proposal proposal, Set<Long> ids, Action action) {
    return ids.stream().sorted().flatMap(id ->
        failure(proposal.delegation(), proposal.roles().get(id), action)
            .map(reason -> new Rejection(id, action, reason)).stream()).findFirst();
  }

  /** 返回首次集合中独有的编号。 */
  private static Set<Long> difference(Set<Long> first, Set<Long> second) {
    return first.stream().filter(id -> !second.contains(id))
        .collect(Collectors.toUnmodifiableSet());
  }
}
