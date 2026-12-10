package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 在当前事务内显式构造不可变领域值，避免JPA代理跨越领域仓储。 */
final class FullPowerJpaDomainMapper {
  private FullPowerJpaDomainMapper() {}

  /** 保留系统当前启用状态以便独立计算有效链。 */
  static ApplicationSystem system(ApplicationSystemEntity row) {
    return new ApplicationSystem(
        row.getId(),
        row.getCode(),
        row.getName(),
        row.isEnabled(),
        ApplicationSystem.Connection.valueOf(row.getConnectionStatus().name()));
  }

  /** 方法和模板属于同一个路由值。 */
  static ApiResource api(ApiResourceEntity row) {
    return new ApiResource(
        row.getId(),
        system(row.getSystem()),
        new ApiResource.Route(row.getHttpMethod(), row.getPathTemplate()),
        row.isEnabled());
  }

  /** 装载完整映射，由权限聚合区分有效归属与历史异常关联。 */
  static Permission permission(PermissionEntity row) {
    return Permission.restore(
        row.getId(),
        system(row.getSystem()),
        row.getParent() == null ? null : row.getParent().getId(),
        row.getCode(),
        row.getName(),
        Permission.Type.valueOf(row.getType().name()),
        row.isEnabled(),
        row.getApis().stream().map(FullPowerJpaDomainMapper::api).collect(Collectors.toUnmodifiableSet()));
  }

  /** 平铺父关系装配领域图，避免递归重建或将 JPA 代理带入领域。 */
  static RoleHierarchy hierarchy(List<RoleEntity> configured) {
    Map<Long, Role> nodes = new HashMap<>();
    Map<Long, Set<Long>> links = new HashMap<>();
    for (RoleEntity child : configured) {
      nodes.computeIfAbsent(child.getId(), ignored -> role(child));
      links.put(
          child.getId(),
          child.getParents().stream()
              .map(
                  parent -> {
                    nodes.computeIfAbsent(parent.getId(), ignored -> role(parent));
                    return parent.getId();
                  })
              .collect(Collectors.toUnmodifiableSet()));
    }
    return new RoleHierarchy(nodes, links);
  }

  /** 按已授或待授角色编号截取可达事实，其他角色的权限图无需装载。 */
  static RoleHierarchy hierarchyFor(RoleJpaRepository rows, Collection<Long> startIds) {
    if (startIds.isEmpty()) {
      return RoleHierarchy.empty();
    }
    Map<Long, Set<Long>> all =
        rows.parentLinks().stream()
            .collect(
                Collectors.groupingBy(
                    RoleJpaRepository.ParentLink::getChildId,
                    Collectors.mapping(
                        RoleJpaRepository.ParentLink::getParentId, Collectors.toSet())));
    Map<Long, Set<Long>> links = new HashMap<>();
    Set<Long> visited = new HashSet<>();
    Set<Long> parentIds = new HashSet<>();
    ArrayDeque<Long> pending = new ArrayDeque<>(startIds);
    while (!pending.isEmpty()) {
      Long childId = pending.removeFirst();
      Set<Long> parents = all.get(childId);
      if (visited.add(childId) && parents != null) {
        links.put(childId, parents);
        parentIds.addAll(parents);
        pending.addAll(parents);
      }
    }
    if (parentIds.isEmpty()) {
      return RoleHierarchy.empty();
    }
    Map<Long, Role> parents =
        rows.findAllById(parentIds).stream()
            .collect(Collectors.toMap(RoleEntity::getId, FullPowerJpaDomainMapper::role));
    return new RoleHierarchy(parents, links);
  }

  /** 人员分页只取角色状态和基础级别，不递归读取权限图。 */
  static Role roleSummary(RoleEntity row) {
    return roleSummary(row, Map.of());
  }

  /** 角色目录带上节点关系，保持对权限集合的轻量读取。 */
  static Role roleSummary(RoleEntity row, Map<Long, Boolean> departmentRules) {
    return new Role(
        row.getId(),
        row.getCode(),
        row.getName(),
        row.getManagementLevel(),
        row.isEnabled(),
        Set.of(),
        Role.Type.valueOf(row.getType().name()),
        row.getOwnerDepartment() == null ? null : department(row.getOwnerDepartment()),
        row.getApplication() == null ? null : system(row.getApplication()),
        departmentRules);
  }

  /** 角色写入和授权策略使用角色的完整直接关联。 */
  static Role role(RoleEntity row) {
    return role(row, Set.of());
  }

  /** 继承写入专门装载直接父编号，无需递归恢复聚合。 */
  static Role roleForInheritance(RoleEntity row) {
    return role(row, row.getParents().stream().map(RoleEntity::getId)
        .collect(Collectors.toUnmodifiableSet()));
  }

  /** 不同装载入口共享同一持久化字段映射。 */
  private static Role role(RoleEntity row, Set<Long> directParentIds) {
    return new Role(
        row.getId(),
        row.getCode(),
        row.getName(),
        row.getManagementLevel(),
        row.isEnabled(),
        row.getPermissions().stream()
            .map(FullPowerJpaDomainMapper::permission)
            .collect(Collectors.toUnmodifiableSet()),
        Role.Type.valueOf(row.getType().name()),
        row.getOwnerDepartment() == null ? null : department(row.getOwnerDepartment()),
        row.getApplication() == null ? null : system(row.getApplication()),
        row.getDepartmentRules(),
        directParentIds);
  }

  /** 保留组织身份和墓碑，在领域内判断节点可见性。 */
  static Department department(DepartmentEntity row) {
    return new Department(
        row.getId(),
        row.getCode(),
        row.getName(),
        row.getParent() == null ? null : row.getParent().getId(),
        Department.Type.valueOf(row.getType().name()),
        row.isDeleted());
  }

  /** 人员基本模型可按场景装配摘要或全部授权事实。 */
  static User user(UserEntity row, Set<Role> roles) {
    return new User(
        row.getId(),
        row.getUsername(),
        row.getPasswordHash(),
        row.getName(),
        row.getPhone(),
        row.getPosition(),
        department(row.getDepartment()),
        row.isEnabled(),
        roles);
  }

  /** 管理目标和当前页只需要角色摘要。 */
  static User person(UserEntity row) {
    return user(
        row,
        row.getRoles().stream()
            .map(FullPowerJpaDomainMapper::roleSummary)
            .collect(Collectors.toUnmodifiableSet()));
  }
}
