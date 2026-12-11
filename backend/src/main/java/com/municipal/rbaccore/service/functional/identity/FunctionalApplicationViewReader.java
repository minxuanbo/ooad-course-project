package com.municipal.rbaccore.service.functional.identity;

import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/** 在读事务边界装载应用身份事实、检查当前准入及缓存响应投影。 */
@Service
@RequiredArgsConstructor
public class FunctionalApplicationViewReader {
  private final UserJpaRepository users;
  private final PermissionJpaRepository permissions;
  private final FunctionalEffectivePermissionService effective;
  private final ApiOperationCatalog operations;

  /** 当前事务专用数据，缓存只存最终的协议投影。 */
  record Access(Map<RoleEntity, Set<RoleEntity>> sources, List<ApplicationPermissions.Permission> permissions) {
    /** 固定事务外壳已完成的准入输入。 */
    Access {
      sources = Map.copyOf(sources);
      permissions = List.copyOf(permissions);
    }
  }

  /** 逐请求装载数据库事实并通过纯函数判断已配置的登录资格。 */
  public Access requireAccess(Long id, String system) {
    UserEntity user = users.findById(id).orElseThrow(BusinessException::unauthorized);
    Map<RoleEntity, Set<RoleEntity>> sources = effective.activeRoleSources(user);
    Set<Long> permissionIds = sources.values().stream().flatMap(Set::stream)
        .flatMap(role -> role.getPermissions().stream()).map(PermissionEntity::getId)
        .collect(Collectors.toUnmodifiableSet());
    List<ApplicationPermissions.Permission> visible = ApplicationPermissions.visible(
        permissions.directPermissions(id, permissionIds, Set.of(system)).stream().map(this::facts).toList());
    if (visible.isEmpty() || !ApplicationPermissions.admits(visible, operations.loginPermission(system))) {
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "该账号没有此应用的有效授权");
    }
    return new Access(sources, visible);
  }

  /** 只缓存本次检查已通过的投影，读键使用同一事务的授权版本。 */
  @Cacheable(
      cacheNames = CacheNames.APPLICATION_IDENTITY,
      condition = "#a2 != null",
      key = "#a2 + ':u' + #a0 + ':s' + #a1")
  public ApplicationIdentityResult view(Long id, String system, String version, Access access) {
    List<ApplicationPermissions.Grant> grants = access.sources().entrySet().stream()
        .map(source -> new ApplicationPermissions.Grant(source.getKey().getCode(),
            source.getValue().stream().map(this::contribution).toList())).toList();
    return ApplicationPermissions.project(id, system, access.permissions(), grants);
  }

  /** 只在读取边界接触实体，核心接收稳定编号、布尔状态和路由。 */
  private ApplicationPermissions.Permission facts(PermissionEntity permission) {
    Long systemId = permission.getSystem().getId();
    List<ApplicationPermissions.Mapping> mappings = permission.getApis().stream()
        .map(api -> new ApplicationPermissions.Mapping(new Route(api.getHttpMethod(), api.getPathTemplate()),
            api.isEnabled() && api.getSystem().isEnabled() && systemId.equals(api.getSystem().getId())))
        .toList();
    return new ApplicationPermissions.Permission(permission.getId(), permission.getCode(),
        permission.getSystem().isEnabled()
            && permission.getSystem().getConnectionStatus() == ConnectionStatus.CONNECTED,
        permission.getType() == PermissionType.API, mappings);
  }

  /** 路由门禁只需贡献者的短码和直接权限编号。 */
  private ApplicationPermissions.Contribution contribution(RoleEntity role) {
    return new ApplicationPermissions.Contribution(role.getCode(), role.getPermissions().stream()
        .map(PermissionEntity::getId).collect(Collectors.toUnmodifiableSet()));
  }
}
