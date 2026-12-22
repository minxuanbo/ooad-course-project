package com.municipal.rbaccore.service.functional.core;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** RBAC1 的父边值。遍历只使用输入快照，不访问实体或数据库。 */
public record RoleInheritance(Map<Long, Set<Long>> edges) {

  /** 防止调用方在决策期间修改输入边。 */
  public RoleInheritance {
    edges = edges.entrySet().stream().collect(
        Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
  }

  /** 配置闭包包含停用关系，供调整和 RBAC2 规则计算。 */
  public Set<Long> configured(Set<Long> roots) {
    return Set.copyOf(walk(roots, ignored -> true));
  }

  /** 不合格节点阻断当前路径，其他有效路径仍然可达。 */
  public List<Long> effective(Set<Long> roots, Set<Long> allowed) {
    return walk(roots, allowed::contains);
  }

  /** 替换孩子的父边时，任何父源能到孩子均会构成环。 */
  public boolean wouldCycle(Long child, Set<Long> proposedParents) {
    return configured(proposedParents).contains(child);
  }

  /** 队列和去重表仅存活于本次调用，结果是不可变的广度优先序列。 */
  private List<Long> walk(Collection<Long> roots, Predicate<Long> allowed) {
    ArrayDeque<Long> queue = new ArrayDeque<>(roots.stream().sorted().toList());
    Set<Long> visited = new LinkedHashSet<>();
    while (!queue.isEmpty()) {
      Long id = queue.removeFirst();
      if (allowed.test(id) && visited.add(id)) {
        queue.addAll(edges.getOrDefault(id, Set.of()).stream().sorted().toList());
      }
    }
    return List.copyOf(visited);
  }
}
