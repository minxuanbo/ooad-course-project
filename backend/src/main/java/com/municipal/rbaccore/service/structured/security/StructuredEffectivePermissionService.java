package com.municipal.rbaccore.service.structured.security;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionResult;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionSource;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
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
public class StructuredEffectivePermissionService implements ManagementAuthorization {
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

  /** 当前任职节点的规则覆盖旧归属，空配置不会开放新角色。 */
  public static boolean applicable(RoleEntity role, Long departmentId, Set<Long> ancestors) {
    if (role.getType() != RoleType.DEPARTMENT_CUSTOM) return true;
    Boolean allowed = role.getDepartmentRules().get(departmentId);
    return allowed != null ? allowed : legacyApplies(role, ancestors);
  }

  /** 既有子树资格只在历史所属部门有效且仍处于祖先链时成立。 */
  public static boolean legacyApplies(RoleEntity role, Set<Long> ancestors) {
    return role.getOwnerDepartment() != null
        && !role.getOwnerDepartment().isDeleted()
        && ancestors.contains(role.getOwnerDepartment().getId());
  }

  private final PermissionJpaRepository permissions;
  private final ManagedApplications applications;
  private final ApiOperationCatalog operations;

  /** 当前账号的有效API按完整同系统启用链计算。 */
  public Set<RbacCatalog.Route> routes(Long userId) {
    return apis.effectiveApis(userId, applicableRoleIds(userId), RbacCatalog.SYSTEM_CODE).stream()
        .map(api -> new RbacCatalog.Route(api.getHttpMethod(), api.getPathTemplate()))
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 管理端独立登录能力必须有效，业务菜单和角色名称不能代替。 */
  public boolean canEnter(Long userId) {
    return routes(userId).contains(RbacCatalog.LOGIN_ROUTE);
  }

  /** 后端只匹配服务端识别的方法与模板，不依赖前端权限参数。 */
  public boolean allows(Long userId, String method, String template) {
    return routes(userId).contains(new RbacCatalog.Route(method, template));
  }

  /** 导航不补入未实际授予的祖先权限。 */
  public List<PermissionEntity> permissions(Long userId) {
    return permissions.effectivePermissions(
        userId, applicableRoleIds(userId), RbacCatalog.SYSTEM_CODE);
  }

  /** 同一事务内返回权限并集、已授角色状态和关联应用状态。 */
  public EffectivePermissionsResult permissionOverview(UserEntity user) {
    Set<Long> applicable = applicableRoleIds(user.getId());
    Map<Long, EffectivePermissionResult> effective = new LinkedHashMap<>();
    Map<Long, SystemResult> systems = new TreeMap<>();
    Map<String, String> loginCodes = new HashMap<>();
    for (Object[] row :
        permissions.permissionsWithAssignedRoles(user.getId(), applications.codes())) {
      PermissionEntity permission = (PermissionEntity) row[0];
      RoleEntity role = (RoleEntity) row[1];
      ApplicationSystemEntity system = permission.getSystem();
      systems.computeIfAbsent(system.getId(), ignored -> permissionSystem(system));
      if (user.isEnabled()
          && role.isEnabled()
          && applicable.contains(role.getId())
          && permission.isEnabled()
          && system.isEnabled()
          && system.getConnectionStatus() == ConnectionStatus.CONNECTED) {
        String loginCode =
            loginCodes.computeIfAbsent(
                system.getCode(), code -> operations.loginCodeFor(code).orElse(""));
        EffectivePermissionResult item =
            effective.computeIfAbsent(
                permission.getId(), ignored -> permissionResult(permission, loginCode));
        item.getSources().add(roleSource(role));
      }
    }
    return new EffectivePermissionsResult(
        new ArrayList<>(effective.values()),
        user.getRoles().stream()
            .sorted(Comparator.comparing(RoleEntity::getId))
            .map(this::roleSource)
            .toList(),
        new ArrayList<>(systems.values()));
  }

  /** 关系、状态与登录标记补充在生成映射之后。 */
  private EffectivePermissionResult permissionResult(
      PermissionEntity permission, String loginCode) {
    EffectivePermissionResult result =
        CloneFactory.copy(new EffectivePermissionResult(), permission);
    ApplicationSystemEntity system = permission.getSystem();
    result.setSystemId(system.getId());
    result.setSystemCode(system.getCode());
    result.setSystemName(system.getName());
    result.setSystemEnabled(system.isEnabled());
    result.setParentId(permission.getParent() == null ? null : permission.getParent().getId());
    result.setLogin(permission.getCode().equals(loginCode));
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
    EffectivePermissionSource source = new EffectivePermissionSource();
    source.setRoleId(role.getId());
    source.setRoleCode(role.getCode());
    source.setRoleName(role.getName());
    source.setRoleEnabled(role.isEnabled());
    return source;
  }

  /** 已登记目录的计划授权子集独立于API可达性，包含无API菜单、按钮和身份标记。 */
  public List<PermissionEntity> assignablePermissions(Long userId) {
    return permissions.plannedPermissions(userId, applicableRoleIds(userId), applications.codes());
  }
}
