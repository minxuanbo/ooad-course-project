package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.LinkedHashMap;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Set;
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

  /** 固定授权候选查询条件，在数据库中先过滤再分页。 */
  public record AssignableRoleCriteria(
      int level,
      boolean customPermitted,
      Set<Long> allowedPermissionIds,
      String q,
      int page,
      int size,
      Set<String> systemCodes,
      Set<Long> manageableOwnerIds,
      Set<Long> targetAncestorIds,
      Long targetDepartmentId) {
    /** 旧调用不开放任何部门角色。 */
    public AssignableRoleCriteria(
        int level,
        boolean customPermitted,
        Set<Long> allowedPermissionIds,
        String q,
        int page,
        int size,
        Set<String> systemCodes) {
      this(
          level,
          customPermitted,
          allowedPermissionIds,
          q,
          page,
          size,
          systemCodes,
          Set.of(),
          Set.of(),
          null);
    }

    /** 未扩展系统目录的调用维持原RBAC语义。 */
    public AssignableRoleCriteria(
        int level,
        boolean customPermitted,
        Set<Long> allowedPermissionIds,
        String q,
        int page,
        int size) {
      this(
          level,
          customPermitted,
          allowedPermissionIds,
          q,
          page,
          size,
          Set.of(ApplicationSystem.CODE_RBAC));
    }

    /** 条件集合不可变，避免查询期间改变授权边界。 */
    public AssignableRoleCriteria {
      allowedPermissionIds = Set.copyOf(allowedPermissionIds);
      systemCodes = Set.copyOf(systemCodes);
      manageableOwnerIds = Set.copyOf(manageableOwnerIds);
      targetAncestorIds = Set.copyOf(targetAncestorIds);
    }
  }
}
