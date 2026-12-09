package com.municipal.rbaccore.service.structured.role;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** 结构化策略直接遍历事务中的 JPA 角色关系。 */
public final class StructuredRoleGraph {
  private StructuredRoleGraph() {}

  /** 从托管实体读取配置，供少量层级维护请求作防环和回读。 */
  public static Set<RoleEntity> reachable(RoleEntity root, Predicate<RoleEntity> allowed) {
    return reachable(root, allowed, RoleEntity::getParents);
  }

  /** 当前员工只批量加载可达的角色，遍历深度不增加数据库往返。 */
  public static Snapshot load(RoleJpaRepository repository, Collection<RoleEntity> assigned) {
    if (assigned.isEmpty()) {
      return new Snapshot(Map.of(), Map.of());
    }
    Map<Long, Set<Long>> parents = new HashMap<>();
    for (RoleJpaRepository.ParentLink link : repository.parentLinks()) {
      parents
          .computeIfAbsent(link.getChildId(), ignored -> new HashSet<>())
          .add(link.getParentId());
    }
    Set<Long> rootIds = assigned.stream().map(RoleEntity::getId).collect(Collectors.toSet());
    Set<Long> wanted = closure(rootIds, parents, ignored -> true);
    wanted.removeAll(rootIds);
    Map<Long, RoleEntity> roles =
        assigned.stream().collect(Collectors.toMap(RoleEntity::getId, Function.identity()));
    if (!wanted.isEmpty()) {
      repository.findAllById(wanted).forEach(role -> roles.put(role.getId(), role));
    }
    return new Snapshot(roles, parents);
  }

  /** 已读出的父拓扑及本次会用到的角色定义。 */
  public record Snapshot(Map<Long, RoleEntity> roles, Map<Long, Set<Long>> parents) {
    /** 沿已批量读取的事实查找每个直接持有角色的有效来源。 */
    public Set<RoleEntity> reachable(RoleEntity root, Predicate<RoleEntity> allowed) {
      return StructuredRoleGraph.reachable(
          root,
          allowed,
          role -> parents.getOrDefault(role.getId(), Set.of()).stream().map(roles::get).toList());
    }
  }

  /** 逆向遍历潜在来源影响，停用关联也要保护。 */
  public static Set<Long> dependantIds(RoleJpaRepository repository, Long source) {
    Map<Long, Set<Long>> children = new HashMap<>();
    for (RoleJpaRepository.ParentLink link : repository.parentLinks()) {
      children
          .computeIfAbsent(link.getParentId(), ignored -> new HashSet<>())
          .add(link.getChildId());
    }
    return closure(Set.of(source), children, ignored -> true);
  }

  /** 不合格的有效权限从来源向下传播，每条继承边最多处理一次。 */
  public static Set<Long> excludedCandidates(
      List<RoleEntity> roots, Predicate<RoleEntity> allowed) {
    Map<Long, Set<Long>> children = new HashMap<>();
    Map<Long, RoleEntity> roles = new HashMap<>();
    for (RoleEntity child : roots) {
      roles.put(child.getId(), child);
      child
          .getParents()
          .forEach(
              parent -> {
                roles.putIfAbsent(parent.getId(), parent);
                children
                    .computeIfAbsent(parent.getId(), ignored -> new HashSet<>())
                    .add(child.getId());
              });
    }
    Set<Long> blocked =
        roles.values().stream()
            .filter(RoleEntity::isEnabled)
            .filter(role -> !allowed.test(role))
            .map(RoleEntity::getId)
            .collect(Collectors.toSet());
    return closure(blocked, children, id -> roles.get(id).isEnabled());
  }

  /** 沿满足条件的完整分支遍历，按角色 ID 去重并停止异常的重复边。 */
  private static Set<RoleEntity> reachable(
      RoleEntity root,
      Predicate<RoleEntity> allowed,
      Function<RoleEntity, Collection<RoleEntity>> parents) {
    Set<RoleEntity> result = new LinkedHashSet<>();
    Set<Long> visited = new LinkedHashSet<>();
    ArrayDeque<RoleEntity> pending = new ArrayDeque<>(List.of(root));
    while (!pending.isEmpty()) {
      RoleEntity role = pending.removeFirst();
      if (visited.add(role.getId()) && allowed.test(role)) {
        result.add(role);
        pending.addAll(parents.apply(role));
      }
    }
    return result;
  }

  /** 返回规则使用的完整已配置来源，保留停用边。 */
  public static Set<Long> configuredIds(Set<Long> roots, Map<Long, Set<Long>> parents) {
    return closure(roots, parents, ignored -> true);
  }

  /** 对编号投影按方向遍历，过滤逻辑由事务脚本给出。 */
  private static Set<Long> closure(
      Set<Long> roots, Map<Long, Set<Long>> links, Predicate<Long> allowed) {
    Set<Long> result = new HashSet<>();
    ArrayDeque<Long> pending = new ArrayDeque<>(roots);
    while (!pending.isEmpty()) {
      Long id = pending.removeFirst();
      if (allowed.test(id) && result.add(id)) {
        pending.addAll(links.getOrDefault(id, Set.of()));
      }
    }
    return result;
  }
}
