package com.municipal.rbaccore.service.functional.role;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.functional.core.RoleInheritance;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** 在事务边界装载角色实体及其编号图，然后调用纯闭包。 */
public final class FunctionalRoleGraph {
  private FunctionalRoleGraph() {}

  /** 管理界面按需要装载可达实体，实际遍历判定委托给不可变编号图。 */
  public static Set<RoleEntity> reachable(RoleEntity root, Predicate<RoleEntity> allowed) {
    Map<Long, RoleEntity> roles = new LinkedHashMap<>();
    ArrayDeque<RoleEntity> next = new ArrayDeque<>();
    next.add(root);
    while (!next.isEmpty()) {
      RoleEntity role = next.remove();
      if (roles.putIfAbsent(role.getId(), role) == null) {
        next.addAll(role.getParents());
      }
    }
    Set<Long> candidates = selectedIds(roles.values(), allowed);
    return entityGraph(roles.values(), RoleEntity::getParents).effective(Set.of(root.getId()), candidates)
        .stream().map(roles::get).collect(Collectors.toUnmodifiableSet());
  }

  /** 批量载入当前直接角色及可达父角色，深度不增加数据库往返。 */
  public static Snapshot load(RoleJpaRepository repository, Collection<RoleEntity> assigned) {
    if (assigned.isEmpty()) {
      return new Snapshot(Map.of(), new RoleInheritance(Map.of()));
    }
    RoleInheritance inheritance = configured(repository);
    Set<Long> roots = selectedIds(assigned, ignored -> true);
    Set<Long> ancestors = inheritance.configured(roots).stream()
        .filter(id -> !roots.contains(id))
        .collect(Collectors.toUnmodifiableSet());
    Map<Long, RoleEntity> roles = assigned.stream()
        .collect(Collectors.toMap(RoleEntity::getId, Function.identity()));
    if (!ancestors.isEmpty()) {
      repository.findAllById(ancestors).forEach(role -> roles.put(role.getId(), role));
    }
    return new Snapshot(Map.copyOf(roles), inheritance);
  }

  /** 用于配置防环，停用边也包含在读取快照中。 */
  public static RoleInheritance configured(RoleJpaRepository repository) {
    return linkGraph(repository.parentLinks(),
        RoleJpaRepository.ParentLink::getChildId, RoleJpaRepository.ParentLink::getParentId);
  }

  /** 按反向边计算受变更影响的所有孩子，包括停用的潜在依赖。 */
  public static Set<Long> dependantIds(RoleJpaRepository repository, Long source) {
    return linkGraph(repository.parentLinks(),
        RoleJpaRepository.ParentLink::getParentId, RoleJpaRepository.ParentLink::getChildId)
        .configured(Set.of(source));
  }

  /** 将权限子集不足的角色向仍启用的孩子传播，供候选查询排除。 */
  public static Set<Long> excludedCandidates(Collection<RoleEntity> roots, Predicate<RoleEntity> allowed) {
    Map<Long, RoleEntity> roles = new LinkedHashMap<>();
    for (RoleEntity root : roots) {
      roles.put(root.getId(), root);
      root.getParents().forEach(parent -> roles.putIfAbsent(parent.getId(), parent));
    }
    Map<Long, Set<Long>> children = roots.stream().flatMap(child ->
        child.getParents().stream().map(parent -> Map.entry(parent.getId(), child.getId())))
        .collect(Collectors.groupingBy(Map.Entry::getKey,
            Collectors.mapping(Map.Entry::getValue, Collectors.toUnmodifiableSet())));
    Set<Long> blocked = selectedIds(roles.values(), role -> role.isEnabled() && !allowed.test(role));
    return Set.copyOf(new RoleInheritance(children)
        .effective(blocked, selectedIds(roles.values(), RoleEntity::isEnabled)));
  }

  /** 按关系两个端点的取值函数投影技术查询结果。 */
  private static RoleInheritance linkGraph(
      Collection<RoleJpaRepository.ParentLink> links,
      Function<RoleJpaRepository.ParentLink, Long> from,
      Function<RoleJpaRepository.ParentLink, Long> to) {
    return new RoleInheritance(links.stream().collect(Collectors.groupingBy(from,
        Collectors.mapping(to, Collectors.toUnmodifiableSet()))));
  }

  /** 直接把已读取的托管关系投影成角色编号图。 */
  private static RoleInheritance entityGraph(
      Collection<RoleEntity> roles, Function<RoleEntity, Collection<RoleEntity>> links) {
    return new RoleInheritance(roles.stream().collect(Collectors.toMap(RoleEntity::getId,
        role -> selectedIds(links.apply(role), ignored -> true))));
  }

  /** 核心只接收满足当前边界条件的角色编号。 */
  private static Set<Long> selectedIds(Collection<RoleEntity> roles, Predicate<RoleEntity> selector) {
    return roles.stream().filter(selector).map(RoleEntity::getId)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 持久化外壳在同一事务中使用实体表做返回投影。 */
  public record Snapshot(Map<Long, RoleEntity> roles, RoleInheritance inheritance) {
    /** 取指定直接角色的已配置来源，用于显示包括停用应用在内的关联元数据。 */
    public Set<RoleEntity> configuredSources(RoleEntity root) {
      return inheritance.configured(Set.of(root.getId())).stream()
          .filter(roles::containsKey).map(roles::get).collect(Collectors.toUnmodifiableSet());
    }
  }
}
