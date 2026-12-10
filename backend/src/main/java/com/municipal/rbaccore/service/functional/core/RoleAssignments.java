package com.municipal.rbaccore.service.functional.core;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 使用当前关联和每个角色的资格值生成整组授撤计划。 */
public final class RoleAssignments {
  private RoleAssignments() {}

  /** 增加需要角色当前生效，撤回只要求调用者能维护相应关联。 */
  public record Eligibility(boolean assignable, boolean revocable) {}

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
    OUT_OF_SCOPE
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

  /** 只检查实际增删，未触及的锁定角色按原样保留。 */
  public static Plan plan(
      Set<Long> current, Set<Long> proposed, Map<Long, Eligibility> eligibility) {
    if (!eligibility.keySet().containsAll(proposed)) {
      return new Plan(Set.of(), Set.of(), Status.UNKNOWN_ROLE);
    }
    Set<Long> added = difference(proposed, current);
    Set<Long> removed = difference(current, proposed);
    if (added.stream().anyMatch(id -> !eligibility.get(id).assignable())
        || removed.stream().anyMatch(id -> !eligibility.containsKey(id) || !eligibility.get(id).revocable())) {
      return new Plan(Set.of(), Set.of(), Status.OUT_OF_SCOPE);
    }
    return new Plan(added, removed, Status.ACCEPTED);
  }

  /** 返回首次集合中独有的编号。 */
  public static Set<Long> difference(Set<Long> first, Set<Long> second) {
    return first.stream().filter(id -> !second.contains(id))
        .collect(Collectors.toUnmodifiableSet());
  }
}
