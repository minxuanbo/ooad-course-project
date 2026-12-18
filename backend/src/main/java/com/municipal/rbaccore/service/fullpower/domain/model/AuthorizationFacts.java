package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 提供完整的角色、权限、API链路事实，包含未启用及外系统项。 */
public record AuthorizationFacts(User user, Set<Long> ancestorIds, RoleHierarchy hierarchy) {
  /** 无继承关系的离线与领域测试仍沿用直接角色事实。 */
  public AuthorizationFacts(User user, Set<Long> ancestorIds) {
    this(user, ancestorIds, RoleHierarchy.empty());
  }

  /** 原构造入口用于不含部门角色的领域事实。 */
  public AuthorizationFacts(User user) {
    this(user, Set.of(user.department().id()));
  }

  /** 防止读取过程中外部修改组织事实。 */
  public AuthorizationFacts {
    ancestorIds = Set.copyOf(ancestorIds);
  }

  /** 权限并集和角色编码使用相同的当前部门适用关系。 */
  public Stream<Role> applicableRoles() {
    if (!user.enabled()) return Stream.empty();
    return user.roles().stream()
        .filter(Role::enabled)
        .filter(role -> role.applicable(user.department().id(), ancestorIds));
  }

  /** 工作台沿当前适用的继承链取并集，停用角色不能提供应用入口。 */
  public Set<Long> workbenchPermissionIds() {
    return roleSources().values().stream()
        .flatMap(Set::stream).flatMap(role -> role.permissions().stream())
        .map(Permission::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
  }

  /** 每个已授角色保留它贡献权限的完整有效来源，一条菱形路径只记录一次。 */
  public Map<Role, Set<Role>> roleSources() {
    Map<Role, Set<Role>> sources = new LinkedHashMap<>();
    applicableRoles()
        .forEach(
            role ->
                sources.put(
                    role, hierarchy.activeSources(role, user.department().id(), ancestorIds)));
    return sources;
  }

  /** 当前角色和权限实例共同决定实际管理路由，多个有效来源按并集保留。 */
  public Set<ApiResource.Route> managementRoutes() {
    return roleSources().values().stream()
        .flatMap(Set::stream).flatMap(role -> role.permissions().stream())
        .flatMap(Permission::managementRoutes)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 完整维护资格要求同一启用的可信根五级账号拥有全部实际路由。 */
  public boolean canMaintain(Long trustedRoot, Set<ApiResource.Route> required) {
    return user.canAdministerRoles()
        && trustedRoot.equals(user.department().id())
        && managementRoutes().containsAll(required);
  }

  /** 计划授权保留停用外部应用的启用权限，避免用停用绕过授予子集。 */
  public Set<Permission> plannedPermissions(Set<String> systems) {
    return roleSources().values().stream()
        .flatMap(Set::stream)
        .flatMap(role -> role.permissions().stream())
        .filter(permission -> permission.selectableIn(systems))
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 外部短码保留当前应用内整个映射链有效的权限。 */
  public Set<Permission> exportedPermissions(String system) {
    return roleSources().values().stream()
        .flatMap(Set::stream)
        .flatMap(role -> role.permissions().stream())
        .filter(permission -> permission.system().code().equals(system) && permission.exportable())
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 直接获授角色和实际贡献权限的角色共同标识一条授权来源。 */
  public record Grant(Role assigned, Role source) {}

  /** 汇总跨应用有效权限与独立来源，按权限编号稳定排序。 */
  public Map<Permission, Set<Grant>> permissionsWithSources(Set<String> systems) {
    return roleSources().entrySet().stream()
        .flatMap(entry -> entry.getValue().stream().flatMap(source -> source.permissions().stream()
            .filter(permission -> permission.activeIn(systems))
            .map(permission -> Map.entry(permission, new Grant(entry.getKey(), source)))))
        .sorted(Map.Entry.comparingByKey(Comparator.comparing(Permission::id)))
        .collect(Collectors.groupingBy(
            Map.Entry::getKey, LinkedHashMap::new,
            Collectors.mapping(Map.Entry::getValue, Collectors.toUnmodifiableSet())));
  }
}
