package com.municipal.rbaccore.service.functional.security;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionResult;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionSource;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.functional.core.ManagementAuthority;
import com.municipal.rbaccore.service.functional.core.PermissionAssignments;
import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleGraph;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 登录准入、实际API和本人权限共用的有效授权计算。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalEffectivePermissionService implements ManagementAuthorization {
  private final ApiResourceJpaRepository apis;
  private final UserJpaRepository users;
  private final DepartmentJpaRepository departments;

  /** 每次按当前组织归属排除已经不适用的部门角色，不缓存分配结论。 */
  public Set<Long> applicableRoleIds(Long userId) {
    return users
        .findById(userId)
        .map(
            user -> {
              Long departmentId = user.getDepartment().getId();
              Set<Long> ancestors = departments.ancestorIds(departmentId);
              return user.getRoles().stream()
                  .filter(role -> applicable(role, departmentId, ancestors))
                  .map(RoleEntity::getId)
                  .collect(Collectors.toUnmodifiableSet());
            })
        .orElse(Set.of());
  }

  /** 保留每个已持有角色到实际贡献者的可用继承分支。 */
  public Map<RoleEntity, Set<RoleEntity>> activeRoleSources(UserEntity user) {
    if (!user.isEnabled()) {
      return Map.of();
    }
    return activeRoleSources(user, FunctionalRoleGraph.load(roles, user.getRoles()));
  }

  /** 使用同一批加载的角色处理当前部门策略及状态。 */
  private Map<RoleEntity, Set<RoleEntity>> activeRoleSources(
      UserEntity user, FunctionalRoleGraph.Snapshot graph) {
    Long departmentId = user.getDepartment().getId();
    Map<Long, RoleAccess.Scope> roleFacts = graph.roles().values().stream().collect(
        Collectors.toUnmodifiableMap(RoleEntity::getId, role -> sourceScope(role, departmentId)));
    Set<Long> assigned = user.getRoles().stream().map(RoleEntity::getId)
        .collect(Collectors.toUnmodifiableSet());
    List<RoleAccess.Source> active = RoleAccess.sources(user.isEnabled(), departmentId,
        departments.ancestorIds(departmentId), assigned, roleFacts, graph.inheritance());
    Map<RoleEntity, Set<RoleEntity>> sources = new LinkedHashMap<>();
    for (RoleAccess.Source source : active) {
      sources.put(graph.roles().get(source.assigned()), source.contributors().stream()
          .map(graph.roles()::get).collect(Collectors.toUnmodifiableSet()));
    }
    return sources;
  }

  /** 只把已验证的有效权限编号交给查询，避免再次读取未验证关系。 */
  private Set<Long> effectivePermissionIds(Long userId) {
    return users
        .findById(userId)
        .map(
            user ->
                activeRoleSources(user).values().stream()
                    .flatMap(Set::stream)
                    .flatMap(role -> role.getPermissions().stream())
                    .map(PermissionEntity::getId)
                    .collect(Collectors.toUnmodifiableSet()))
        .orElse(Set.of());
  }

  /** 当前任职节点的规则覆盖旧归属，空配置不会开放新角色。 */
  public static boolean applicable(RoleEntity role, Long departmentId, Set<Long> ancestors) {
    return role.getType() != RoleType.DEPARTMENT_CUSTOM
        || RoleAccess.applicable(roleScope(role, departmentId), departmentId, ancestors);
  }

  /** 部门挂载用于委派。历史部门角色也用同一规则核对原适用范围。 */
  public static boolean departmentAvailable(RoleEntity role, Long departmentId, Set<Long> ancestors) {
    return RoleAccess.departmentAvailable(roleScope(role, departmentId), departmentId, ancestors);
  }

  /** 只有历史部门角色的实际生效判断需要读取部门挂载。 */
  private static RoleAccess.Scope sourceScope(RoleEntity role, Long department) {
    if (role.isEnabled() && role.getType() == RoleType.DEPARTMENT_CUSTOM) {
      return roleScope(role, department);
    }
    return new RoleAccess.Scope(role.isEnabled(), role.getType() == RoleType.DEPARTMENT_CUSTOM, null, Map.of());
  }

  /** 只向核心传递当前目标节点的一项显式配置和既有归属。 */
  public static RoleAccess.Scope roleScope(RoleEntity role, Long department) {
    Boolean explicitlyAvailable = role.getDepartmentRules().get(department);
    Map<Long, Boolean> explicit = explicitlyAvailable == null ? Map.of() : Map.of(department, explicitlyAvailable);
    return new RoleAccess.Scope(role.isEnabled(), role.getType() == RoleType.DEPARTMENT_CUSTOM,
        activeLegacyOwner(role), explicit);
  }

  /** 回收显式配置时，单独判断旧归属，不读取或误用当前目标的配置。 */
  public static boolean legacyApplies(RoleEntity role, Set<Long> ancestors) {
    return RoleAccess.legacyApplies(
        new RoleAccess.Scope(role.isEnabled(), true, activeLegacyOwner(role), Map.of()), ancestors);
  }

  /** 已删除的历史部门不能作为资格来源。 */
  private static Long activeLegacyOwner(RoleEntity role) {
    return role.getOwnerDepartment() == null || role.getOwnerDepartment().isDeleted()
        ? null : role.getOwnerDepartment().getId();
  }

  private final PermissionJpaRepository permissions;
  private final ManagedApplications applications;
  private final ApplicationPermissionCatalog catalog;
  private final RoleJpaRepository roles;

  /** 在外壳将托管权限转换成独立的授权事实。 */
  public static PermissionAssignments.Permission permissionFacts(PermissionEntity permission) {
    return new PermissionAssignments.Permission(permission.getId(), permission.getSystem().getCode(),
        permission.isEnabled(), permission.getSystem().isEnabled());
  }

  /** 仓储只读原始关联与当前状态，是否形成有效链由函数决定。 */
  public Set<RbacCatalog.Route> routes(Long userId) {
    Set<Long> contributors = effectivePermissionIds(userId);
    if (contributors.isEmpty()) {
      return Set.of();
    }
    return ManagementAuthority.effectiveRoutes(apis.routeFacts(userId, contributors, RbacCatalog.SYSTEM_CODE)
        .stream().map(FunctionalEffectivePermissionService::routeCandidate).toList());
  }

  /** 在外壳把当前 JPA 行转换为无框架引用的路由事实。 */
  private static ManagementAuthority.RouteCandidate routeCandidate(ApiResourceJpaRepository.RouteFacts row) {
    return new ManagementAuthority.RouteCandidate(new RbacCatalog.Route(row.getRouteMethod(), row.getRoutePath()),
        row.getPermissionSystemId(), row.getRouteSystemId(), row.getSubjectEnabled(), true,
        row.getPermissionEnabled(), row.getRouteEnabled(),
        row.getApplicationEnabled() && row.getApplicationStatus() == ConnectionStatus.CONNECTED);
  }

  /** 管理端独立登录能力必须有效，业务菜单和角色名称不能代替。 */
  public boolean canEnter(Long userId) {
    return routes(userId).contains(RbacCatalog.LOGIN_ROUTE);
  }

  /** 后端只匹配服务端识别的方法与模板，不依赖前端权限参数。 */
  public boolean allows(Long userId, String method, String template) {
    return routes(userId).contains(new RbacCatalog.Route(method, template));
  }

  /** 同一事务内返回权限并集、已授角色状态和关联应用状态。 */
  public EffectivePermissionsResult permissionOverview(UserEntity user, boolean global) {
    Map<Long, EffectivePermissionResult> effective = new TreeMap<>();
    Map<Long, SystemResult> systems = new TreeMap<>();
    Map<String, String> loginCodes = new HashMap<>();
    Set<String> registered = applications.codes();
    FunctionalRoleGraph.Snapshot graph = FunctionalRoleGraph.load(roles, user.getRoles());
    user.getRoles().stream()
        .flatMap(role -> graph.configuredSources(role).stream())
        .flatMap(role -> role.getPermissions().stream())
        .map(PermissionEntity::getSystem)
        .filter(system -> registered.contains(system.getCode()))
        .forEach(
            system -> systems.computeIfAbsent(system.getId(), ignored -> permissionSystem(system)));
    activeRoleSources(user, graph)
        .forEach(
            (assigned, sources) ->
                sources.stream()
                    .sorted(Comparator.comparing(RoleEntity::getId))
                    .forEach(
                        source ->
                            source.getPermissions().stream()
                                .filter(permission -> activeForOverview(permission, registered))
                                .forEach(
                                    permission -> {
                                      String loginCode =
                                          loginCodes.computeIfAbsent(
                                              permission.getSystem().getCode(),
                                              code -> catalog.loginCodeFor(code).orElse(""));
                                      EffectivePermissionResult item =
                                          effective.computeIfAbsent(
                                              permission.getId(),
                                              ignored -> permissionResult(permission, loginCode, global));
                                      item.getSources().add(roleSource(source, assigned));
                                    })));
    return new EffectivePermissionsResult(
        new ArrayList<>(effective.values()),
        user.getRoles().stream()
            .sorted(Comparator.comparing(RoleEntity::getId))
            .map(this::roleSource)
            .toList(),
        new ArrayList<>(systems.values()));
  }

  /** 权限和应用必须同时启用，关联应用必须已接入。 */
  private boolean activeForOverview(PermissionEntity permission, Set<String> registered) {
    ApplicationSystemEntity system = permission.getSystem();
    return permission.isEnabled()
        && system.isEnabled()
        && registered.contains(system.getCode())
        && system.getConnectionStatus() == ConnectionStatus.CONNECTED;
  }

  /** 关系、状态与登录标记补充在生成映射之后。 */
  private EffectivePermissionResult permissionResult(
      PermissionEntity permission, String loginCode, boolean global) {
    EffectivePermissionResult result =
        CloneFactory.copy(new EffectivePermissionResult(), permission);
    ApplicationSystemEntity system = permission.getSystem();
    result.setSystemId(system.getId());
    result.setSystemCode(system.getCode());
    result.setSystemName(system.getName());
    result.setSystemEnabled(system.isEnabled());
    result.setParentId(permission.getParent() == null ? null : permission.getParent().getId());
    result.setLogin(permission.getCode().equals(loginCode));
    if (RbacCatalog.SYSTEM_CODE.equals(system.getCode())) {
      result.setNavigationMenu(
          RbacCatalog.navigationMenuForRead(permission.getCode(),
              route -> permission.getApis().stream().anyMatch(
                  api -> api.isEnabled()
                      && system.getId().equals(api.getSystem().getId())
                      && route.method().equals(api.getHttpMethod())
                      && route.path().equals(api.getPathTemplate())),
              global));
    }
    result.setSources(new ArrayList<>());
    return result;
  }

  /** 关联应用即使停用也单独返回，供详情展示。 */
  private SystemResult permissionSystem(ApplicationSystemEntity system) {
    SystemResult result = CloneFactory.copy(new SystemResult(), system);
    result.setEnabled(system.isEnabled());
    return result;
  }

  /** 来源角色只保留展示与追溯需要的稳定身份和状态。 */
  private EffectivePermissionSource roleSource(RoleEntity role) {
    return roleSource(role, role);
  }

  /** 从一次实际继承来源映射相应的直接持有角色。 */
  private EffectivePermissionSource roleSource(RoleEntity role, RoleEntity assigned) {
    EffectivePermissionSource source = new EffectivePermissionSource();
    source.setRoleId(role.getId());
    source.setRoleCode(role.getCode());
    source.setRoleName(role.getName());
    source.setRoleEnabled(role.isEnabled());
    source.setAssignedRoleId(assigned.getId());
    source.setAssignedRoleName(assigned.getName());
    source.setInherited(!role.getId().equals(assigned.getId()));
    return source;
  }

  /** 已登记目录的计划授权子集独立于API可达性，包含无API菜单、按钮和身份标记。 */
  public List<PermissionEntity> assignablePermissions(Long userId) {
    return permissions.plannedPermissions(userId, effectivePermissionIds(userId), applications.codes());
  }
}
