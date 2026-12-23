package com.municipal.rbaccore.service.fullpower.domain.model.constraint;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 从已保存的直接关系构造两种去重的配置闭包，规则状态与运行时启用状态独立。 */
public final class ConstraintMemberships {
  private final Map<Long, Set<Long>> users;
  private final Map<Long, Set<Long>> roles;
  private final Map<Long, Set<Long>> assignments;
  private final Map<Long, Set<Long>> permissions;
  private final Map<Long, Set<Long>> closures = new HashMap<>();

  /** 一次构造当前配置，已停用的授予链仍属于静态规则的范围。 */
  public ConstraintMemberships(
      Map<Long, Set<Long>> users, Map<Long, Set<Long>> permissions, Map<Long, Set<Long>> parents) {
    this.assignments = users;
    this.permissions = permissions;
    this.users = new LinkedHashMap<>();
    users.forEach((user, assigned) -> {
      Set<Long> members = new HashSet<>();
      assigned.forEach(role -> members.addAll(sources(role, parents)));
      this.users.put(user, Set.copyOf(members));
    });
    roles = new LinkedHashMap<>();
    for (Long role : permissions.keySet()) {
      Set<Long> members = new HashSet<>();
      sources(role, parents).forEach(
          source -> members.addAll(permissions.getOrDefault(source, Set.of())));
      roles.put(role, Set.copyOf(members));
    }
  }

  /** 只为发生冲突的主体展开来源，父链共享的权限仍保留每条独立来源。 */
  public Map<Long, Set<Long>> contributions(ConstraintRule rule, Long subject) {
    Map<Long, Set<Long>> result = new LinkedHashMap<>();
    if (rule.relation() == ConstraintRule.Relation.USER_ROLE) {
      assignments.get(subject).forEach(role -> result.put(role, closures.get(role)));
    } else {
      closures.get(subject).forEach(role -> result.put(role, permissions.getOrDefault(role, Set.of())));
    }
    return Map.copyOf(result);
  }

  /** 返回与指定规则冲突的首个主体编号。 */
  public Optional<Long> violation(ConstraintRule rule, ConstraintRuleType type) {
    Map<Long, Set<Long>> relation =
        rule.relation() == ConstraintRule.Relation.USER_ROLE ? users : roles;
    return relation.entrySet().stream().filter(entry -> rule.rejects(type, entry.getValue()))
        .map(Map.Entry::getKey).findFirst();
  }

  /** 在同一快照内缓存每一个直接授予或配置角色的可达编号。 */
  private Set<Long> sources(
      Long role, Map<Long, Set<Long>> parents) {
    return closures.computeIfAbsent(role, id -> {
      Set<Long> result = new HashSet<>();
      ArrayDeque<Long> pending = new ArrayDeque<>();
      pending.add(id);
      while (!pending.isEmpty()) {
        Long candidate = pending.removeFirst();
        if (result.add(candidate)) {
          pending.addAll(parents.getOrDefault(candidate, Set.of()));
        }
      }
      return Set.copyOf(result);
    });
  }
}
