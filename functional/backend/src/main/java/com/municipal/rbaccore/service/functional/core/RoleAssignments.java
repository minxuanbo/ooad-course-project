package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.functional.core.PermissionAssignments.Permission;
import com.municipal.rbaccore.service.port.role.RoleType;
import java.util.Map;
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
                           Set<Long> manageable, Set<Long> ancestors) {
    /** 事务里的可管理部门和祖先集合只用于本次决策。 */
    public Delegation {
      manageable = Set.copyOf(manageable);
      ancestors = Set.copyOf(ancestors);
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

  /** 业务拒绝由外壳翻译为已有错误契约。 */
  public enum Status {
    ACCEPTED,
    UNKNOWN_ROLE,
    CANNOT_ASSIGN,
    CANNOT_REVOKE
  }

  /** 保存前的不可变实际差量。 */
  public record Plan(Set<Long> added, Set<Long> removed, Status status) {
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
  public record Proposal(Set<Long> current, Set<Long> proposed, Delegation delegation,
                         Map<Long, Role> roles, Set<Long> ownPermissions, Set<String> applications) {
    /** 冻结操作人、关联和应用目录，计划不能随输入变化。 */
    public Proposal {
      current = Set.copyOf(current);
      proposed = Set.copyOf(proposed);
      roles = Map.copyOf(roles);
      ownPermissions = Set.copyOf(ownPermissions);
      applications = Set.copyOf(applications);
    }
  }

  /** 停用项不能新授。其余角色仅在检查旧归属或非管理员的委派范围时读取部门配置。 */
  public static boolean needsScope(
      Delegation actor, Integer level, RoleType type, boolean enabled, boolean adding) {
    if (adding && !enabled) {
      return false;
    }
    return adding && type == RoleType.DEPARTMENT_CUSTOM || level == null && !actor.administrator();
  }

  /** 新授需启用且适用，撤回允许处理已停用角色。外层据此延迟读取父链。 */
  public static boolean mayDelegate(Delegation actor, Integer level, boolean custom,
                                    RoleAccess.Scope scope, boolean adding) {
    return (!adding || scope.enabled() && RoleAccess.applicable(scope, actor.department(), actor.ancestors()))
        && permitsDelegation(actor, level, custom, scope);
  }

  /** 计划权限对新增和撤回同样生效，比较权限编号而非接口路径。 */
  public static boolean permits(Delegation actor, Role role, boolean adding,
                                Set<Long> ownPermissions, Set<String> applications) {
    return mayDelegate(actor, role.level(), role.custom(), role.scope(), adding)
        && PermissionAssignments.withinSubset(role.permissions(), ownPermissions, applications);
  }

  /** 先查未知角色，再查新增和撤回资格。任一失败都不返回可写入的局部差量。 */
  public static Plan decide(Proposal proposal) {
    Set<Long> added = difference(proposal.proposed(), proposal.current());
    Set<Long> removed = difference(proposal.current(), proposal.proposed());
    if (!proposal.roles().keySet().containsAll(added)) {
      return new Plan(Set.of(), Set.of(), Status.UNKNOWN_ROLE);
    }
    if (!allowed(proposal, added, true)) {
      return new Plan(Set.of(), Set.of(), Status.CANNOT_ASSIGN);
    }
    if (!allowed(proposal, removed, false)) {
      return new Plan(Set.of(), Set.of(), Status.CANNOT_REVOKE);
    }
    return new Plan(added, removed, Status.ACCEPTED);
  }

  /** 缺少原角色事实时拒绝撤回，不把它视为没有权限的空角色。 */
  private static boolean allowed(Proposal proposal, Set<Long> ids, boolean adding) {
    return ids.stream().allMatch(id -> {
      Role role = proposal.roles().get(id);
      return role != null && permits(proposal.delegation(), role, adding,
          proposal.ownPermissions(), proposal.applications());
    });
  }

  /** 返回首次集合中独有的编号。 */
  private static Set<Long> difference(Set<Long> first, Set<Long> second) {
    return first.stream().filter(id -> !second.contains(id))
        .collect(Collectors.toUnmodifiableSet());
  }
}
