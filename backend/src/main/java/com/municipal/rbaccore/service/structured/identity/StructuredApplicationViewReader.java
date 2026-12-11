package com.municipal.rbaccore.service.structured.identity;

import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Structured 策略的外部应用身份投影缓存。
 *
 * <p>令牌、应用启用和账号状态在调用方逐请求校验；本类只缓存按人员与应用作用域隔离的
 * 角色、短权限码和 API 映射，缓存键使用当前 MySQL 快照中的授权版本。
 */
@Service
@RequiredArgsConstructor
public class StructuredApplicationViewReader {
  private final UserJpaRepository users;
  private final PermissionJpaRepository permissions;
  private final StructuredEffectivePermissionService effective;
  private final ApiOperationCatalog operations;

  /** 已校验的角色来源及有效权限，供当前读事务装配响应。 */
  record Access(
      Map<RoleEntity, Set<RoleEntity>> roleSources, List<PermissionEntity> direct, List<String> codes) {}

  /** 逐请求核对当前应用准入，外部登录与查询使用同一规则。 */
  public Access requireAccess(Long id, String system) {
    UserEntity user = users.findById(id).orElseThrow(BusinessException::unauthorized);
    Map<RoleEntity, Set<RoleEntity>> roleSources = effective.activeRoleSources(user);
    Set<Long> applicablePermissions =
        roleSources.values().stream()
            .flatMap(Set::stream)
            .flatMap(role -> role.getPermissions().stream())
            .map(PermissionEntity::getId)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    List<PermissionEntity> direct =
        permissions.directPermissions(id, applicablePermissions, Set.of(system)).stream()
            .filter(this::exportable)
            .toList();
    List<String> codes =
        direct.stream()
            .map(PermissionEntity::getCode)
            .distinct()
            .sorted()
            .toList();
    if (codes.isEmpty()
        || operations.loginPermission(system).filter(code -> !codes.contains(code)).isPresent())
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "该账号没有此应用的有效授权");
    return new Access(roleSources, direct, codes);
  }

  /** 只缓存通过本次准入后的响应投影。 */
  @Cacheable(
      cacheNames = CacheNames.APPLICATION_IDENTITY,
      condition = "#a2 != null",
      key = "#a2 + ':u' + #a0 + ':s' + #a1")
  public ApplicationIdentityResult view(Long id, String system, String version, Access access) {
    Map<RoleEntity, Set<RoleEntity>> roleSources = access.roleSources();
    List<PermissionEntity> direct = access.direct();
    Set<Long> ids =
        direct.stream()
            .map(PermissionEntity::getId)
            .collect(java.util.stream.Collectors.toSet());
    List<String> roles =
        roleSources.entrySet().stream()
            .filter(
                entry ->
                    entry.getValue().stream()
                        .flatMap(role -> role.getPermissions().stream())
                        .anyMatch(permission -> ids.contains(permission.getId())))
            .map(entry -> entry.getKey().getCode())
            .distinct()
            .sorted()
            .toList();
    Map<String, List<RbacCatalog.Route>> apiFacts =
        direct.stream()
            .collect(
                java.util.stream.Collectors.toUnmodifiableMap(
                    PermissionEntity::getCode,
                    permission ->
                        permission.getApis().stream()
                            .map(
                                api ->
                                    new RbacCatalog.Route(
                                        api.getHttpMethod(), api.getPathTemplate()))
                            .sorted(
                                java.util.Comparator.comparing(RbacCatalog.Route::method)
                                    .thenComparing(RbacCatalog.Route::path))
                            .toList()));
    // 条件 API 只采用当前应用的授权来源，不引入其他应用的父角色。
    Set<String> operationRoles = new java.util.HashSet<>(roles);
    roleSources.forEach(
        (assigned, sources) ->
            sources.stream()
                .filter(
                    source ->
                        source.getPermissions().stream()
                            .anyMatch(permission -> ids.contains(permission.getId())))
                .map(RoleEntity::getCode)
                .forEach(operationRoles::add));
    return new ApplicationIdentityResult(
        id.toString(), roles, access.codes(), system, apiFacts, operationRoles);
  }

  /** 无API的菜单与资格权限直接生效；有映射的短码要求全部映射同系统且启用。 */
  private boolean exportable(PermissionEntity permission) {
    return permission.getSystem().isEnabled()
        && permission.getSystem().getConnectionStatus() == ConnectionStatus.CONNECTED
        && (permission.getType() != PermissionType.API || !permission.getApis().isEmpty())
        && permission.getApis().stream()
            .allMatch(
                api ->
                    api.isEnabled()
                        && api.getSystem().isEnabled()
                        && api.getSystem().getId().equals(permission.getSystem().getId()));
  }
}
