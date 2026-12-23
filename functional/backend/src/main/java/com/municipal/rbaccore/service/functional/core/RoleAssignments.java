package com.municipal.rbaccore.service.functional.core;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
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

  /** 同一锁内的配置和资格快照，后续计算不再接触实体或延迟加载的集合。 */
  public record Proposal(Set<Long> current, Set<Long> proposed, Map<Long, Eligibility> eligibility) {
    /** 在边界处冻结调用方提供的三个集合。 */
    public Proposal {
      current = Set.copyOf(current);
      proposed = Set.copyOf(proposed);
      eligibility = Map.copyOf(eligibility);
    }
  }

  /** 先拒绝未知编号，再组合增授、撤回两个谓词。任一失败均返回空差量。 */
  public static Plan decide(Proposal proposal) {
    if (!proposal.eligibility().keySet().containsAll(proposal.proposed())) {
      return new Plan(Set.of(), Set.of(), Status.UNKNOWN_ROLE);
    }
    Set<Long> added = difference(proposal.proposed(), proposal.current());
    Set<Long> removed = difference(proposal.current(), proposal.proposed());
    Predicate<Map<Long, Eligibility>> allowed = eligible(added, Eligibility::assignable)
        .and(eligible(removed, Eligibility::revocable));
    return allowed.test(proposal.eligibility())
        ? new Plan(added, removed, Status.ACCEPTED)
        : new Plan(Set.of(), Set.of(), Status.OUT_OF_SCOPE);
  }

  /** 对变化集合应用本次操作的资格判断，不可改但原样保留的关联不参加判断。 */
  private static Predicate<Map<Long, Eligibility>> eligible(
      Set<Long> changed, Predicate<Eligibility> check) {
    return facts -> changed.stream().allMatch(id -> facts.containsKey(id) && check.test(facts.get(id)));
  }

  /** 返回首次集合中独有的编号。 */
  private static Set<Long> difference(Set<Long> first, Set<Long> second) {
    return first.stream().filter(id -> !second.contains(id))
        .collect(Collectors.toUnmodifiableSet());
  }
}
