package com.municipal.rbaccore.service.functional.core;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 将任职、部门授权配置和启用状态组合成实际可贡献权限的角色来源。 */
public final class RoleAccess {
  private RoleAccess() {}

  /** 角色适用性只需要这些值，历史归属仅保存有效部门的编号。 */
  public record Scope(boolean enabled, boolean departmentRole, Long legacyOwner,
                      Map<Long, Boolean> departmentRules) {
    /** 按快照保存显式部门配置和停用覆盖。 */
    public Scope {
      departmentRules = Map.copyOf(departmentRules);
    }
  }

  /** 单次决策的直接持有角色及其各个有效来源。 */
  public record Source(Long assigned, List<Long> contributors) {
    /** 来源可用于构建权限追溯，调用者不能改写。 */
    public Source {
      contributors = List.copyOf(contributors);
    }
  }

  /** 节点显式配置优先，历史所属部门仅在目标祖先链中生效。 */
  public static boolean departmentAvailable(Scope role, Long department, Set<Long> ancestors) {
    return role.departmentRules().getOrDefault(department, legacyApplies(role, ancestors));
  }

  /** 模型中的空历史归属代表无有效部门。 */
  public static boolean legacyApplies(Scope role, Set<Long> ancestors) {
    return role.legacyOwner() != null && ancestors.contains(role.legacyOwner());
  }

  /** 只有历史部门角色以部门可用配置决定当前授予是否有效。 */
  public static boolean applicable(Scope role, Long department, Set<Long> ancestors) {
    return !role.departmentRole() || departmentAvailable(role, department, ancestors);
  }

  /** 每个直接持有角色单独追溯，菱形继承在同一来源链上去重。 */
  public static List<Source> sources(
      boolean userEnabled, Long department, Set<Long> ancestors, Set<Long> assigned,
      Map<Long, Scope> roles, RoleInheritance inheritance) {
    if (!userEnabled) {
      return List.of();
    }
    Set<Long> allowed = roles.entrySet().stream()
        .filter(entry -> entry.getValue().enabled() && applicable(entry.getValue(), department, ancestors))
        .map(Map.Entry::getKey)
        .collect(Collectors.toUnmodifiableSet());
    return assigned.stream()
        .filter(allowed::contains)
        .sorted()
        .map(root -> new Source(root, inheritance.effective(Set.of(root), allowed)))
        .toList();
  }

  /** 调动只撤回至少在一端不适用的直接角色。停用不会取消已有分配。 */
  public static Set<Long> withdrawals(Map<Long, Scope> roles, Long source, Set<Long> before,
                                      Long destination, Set<Long> after) {
    return roles.entrySet().stream()
        .filter(entry -> !applicable(entry.getValue(), source, before)
            || !applicable(entry.getValue(), destination, after))
        .map(Map.Entry::getKey)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 需要保护已有分配时先查占用。显式值为空表示移除挂载，假值覆盖历史归属。 */
  public record Availability(boolean checkAssignments, Boolean explicit) {}

  /** 统一自定义角色新增挂载只扩大委派范围，历史部门角色还会改变当前资格。 */
  public static Availability availability(Scope role, Long department, Set<Long> ancestors,
                                          boolean requested) {
    boolean changed = departmentAvailable(role, department, ancestors) != requested;
    boolean check = changed && (!requested || role.departmentRole());
    Boolean explicit = requested || legacyApplies(role, ancestors) ? requested : null;
    return new Availability(check, explicit);
  }
}
