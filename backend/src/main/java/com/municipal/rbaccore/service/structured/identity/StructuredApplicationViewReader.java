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
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Structured 策略的外部应用身份投影缓存。
 *
 * <p>令牌、应用启用和账号状态在调用方逐请求校验；本类只缓存按人员与应用作用域隔离的
 * 角色、短权限码和 API 映射，写请求提交后共享版本推进使快照失效。
 */
@Service
@RequiredArgsConstructor
public class StructuredApplicationViewReader {
  private final UserJpaRepository users;
  private final PermissionJpaRepository permissions;
  private final StructuredEffectivePermissionService effective;
  private final ApiOperationCatalog operations;

  /** 应用身份投影按人员编号和应用短码缓存，避免每个外部请求重建授权链。 */
  @Cacheable(
      cacheNames = CacheNames.APPLICATION_IDENTITY,
      key = "@cacheVersion.current() + ':u' + #a0 + ':s' + #a1")
  public ApplicationIdentityResult view(Long id, String system) {
    UserEntity user = users.findById(id).orElseThrow(BusinessException::unauthorized);
    java.util.Map<RoleEntity, Set<RoleEntity>> roleSources = effective.activeRoleSources(user);
    Set<Long> applicableRoles =
        roleSources.values().stream()
            .flatMap(Set::stream)
            .map(RoleEntity::getId)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    List<PermissionEntity> direct =
        permissions.directPermissions(id, applicableRoles, Set.of(system));
    List<String> codes =
        direct.stream()
            .filter(this::exportable)
            .map(PermissionEntity::getCode)
            .distinct()
            .sorted()
            .toList();
    if (codes.isEmpty()
        || operations.loginPermission(system).filter(code -> !codes.contains(code)).isPresent())
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "该账号没有此应用的有效授权");
    Set<Long> ids =
        direct.stream()
            .filter(this::exportable)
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
    java.util.Map<String, List<RbacCatalog.Route>> apiFacts =
        direct.stream()
            .filter(this::exportable)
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
        id.toString(), roles, codes, system, apiFacts, operationRoles);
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
