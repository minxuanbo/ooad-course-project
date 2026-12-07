package com.municipal.rbaccore.service.ddd.domain.model;

import com.municipal.rbaccore.service.ddd.domain.model.policy.AuthorizationPolicy;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 当前角色定义及其父关系的不可变图，边从获得权限的角色指向来源。 */
public record RoleHierarchy(Map<Long, Role> roles, Map<Long, Set<Long>> links) {
  /** 保留完整的图快照，替换不会修改构造时传入的集合。 */
  public RoleHierarchy {
    roles = Map.copyOf(roles);
    links =
        links.entrySet().stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
  }

  /** 没有配置时，每个已授角色只贡献自身权限。 */
  public static RoleHierarchy empty() {
    return new RoleHierarchy(Map.of(), Map.of());
  }

  /** 当前角色的直接父角色，包含仍在配置中的停用项。 */
  public Stream<Role> parents(Long id) {
    return links.getOrDefault(id, Set.of()).stream().map(roles::get);
  }

  /** 返回配置可达的全部父角色，用于层级维护和循环保护。 */
  public Stream<Role> ancestors(Role role) {
    return reachable(role, ignored -> true).stream().filter(node -> !node.id().equals(role.id()));
  }

  /** 当前角色和所有能连续通过适用与启用检查的父角色。 */
  public Set<Role> activeSources(Role role, Long departmentId, Set<Long> ancestorIds) {
    return reachable(role, node -> node.enabled() && node.applicable(departmentId, ancestorIds));
  }

  /** 可授予校验覆盖可能生效的父权限，部门策略的当前开关不缩小该上限。 */
  public boolean withinPermissionSubset(Role role, Set<Long> allowed, Set<String> systems) {
    return reachable(role, node -> node.id().equals(role.id()) || node.enabled()).stream()
        .allMatch(node -> withinDirectSubset(node, allowed, systems));
  }

  /** 计算持有本角色或任何下游角色会受到部门可用关系变更的潜在影响。 */
  public Set<Long> dependantsOf(Long source) {
    return descendants(Set.of(source), ignored -> true);
  }

  /** 候选列表一次传播不合格来源，跳过停用节点隔断的分支。 */
  public Set<Long> excludedCandidates(Set<Long> allowed, Set<String> systems) {
    Set<Long> disallowed =
        roles.values().stream()
            .filter(Role::enabled)
            .filter(role -> !withinDirectSubset(role, allowed, systems))
            .map(Role::id)
            .collect(Collectors.toSet());
    return descendants(disallowed, id -> roles.get(id).enabled());
  }

  /** 逐条沿反向边传播，每个下游节点最多访问一次。 */
  private Set<Long> descendants(Set<Long> seeds, Predicate<Long> allowed) {
    Map<Long, Set<Long>> children = new HashMap<>();
    links.forEach(
        (child, parents) ->
            parents.forEach(
                parent -> children.computeIfAbsent(parent, ignored -> new HashSet<>()).add(child)));
    Set<Long> result = new HashSet<>();
    ArrayDeque<Long> pending = new ArrayDeque<>(seeds);
    while (!pending.isEmpty()) {
      Long id = pending.removeFirst();
      if (allowed.test(id) && result.add(id)) {
        pending.addAll(children.getOrDefault(id, Set.of()));
      }
    }
    return result;
  }

  /** 单个角色的权限是否全部处于可授范围。 */
  private boolean withinDirectSubset(Role role, Set<Long> allowed, Set<String> systems) {
    return role.permissions().stream()
        .allMatch(
            permission ->
                systems.contains(permission.system().code())
                    && (!AuthorizationPolicy.planned(permission, systems)
                        || allowed.contains(permission.id())));
  }

  /** 新父集合必须实际存在且加入任何一条边后均无法回到当前角色。 */
  public ParentChange replaceParents(Role child, Collection<Long> requested, Set<Role> selected) {
    Set<Long> ids = selected.stream().map(Role::id).collect(Collectors.toUnmodifiableSet());
    if (ids.size() != selected.size()
        || ids.size() != requested.size()
        || !ids.equals(Set.copyOf(requested))) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.UNKNOWN_ROLE_PARENT, "父角色不存在");
    }
    for (Role parent : selected) {
      if (reachable(parent, node -> true).stream().anyMatch(node -> node.id().equals(child.id()))) {
        throw new DomainRuleViolation(
            DomainRuleViolation.Rule.ROLE_INHERITANCE_CYCLE, "角色不能继承自身或形成循环");
      }
    }
    return new ParentChange(child.id(), ids);
  }

  /** 遍历时按身份去重，菱形路径只产生一个来源。 */
  private Set<Role> reachable(Role root, Predicate<Role> allowed) {
    Set<Role> result = new LinkedHashSet<>();
    Set<Long> visited = new LinkedHashSet<>();
    ArrayDeque<Role> pending = new ArrayDeque<>(List.of(root));
    while (!pending.isEmpty()) {
      Role role = pending.removeFirst();
      if (visited.add(role.id()) && allowed.test(role)) {
        result.add(role);
        parents(role.id()).forEach(pending::addLast);
      }
    }
    return result;
  }

  /** 保存的是根锁内已通过验证的完整直接关系。 */
  public record ParentChange(Long roleId, Set<Long> parentIds) {
    /** 让持久化看到校验时的同一组编号。 */
    public ParentChange {
      parentIds = Set.copyOf(parentIds);
    }
  }
}
