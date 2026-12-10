package com.municipal.rbaccore.service.functional.security;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.auth.IdentityResult;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Functional 策略的授权只读快照缓存入口。
 *
 * <p>调用方必须先完成令牌、账号状态和入口准入检查；本类只缓存检查通过后的身份与有效权限投影。
 * 键带共享版本与人员编号，写请求提交时版本推进使旧快照失效。
 */
@Service
@RequiredArgsConstructor
public class FunctionalAuthorizationSnapshotReader {
  private final UserJpaRepository users;
  private final FunctionalEffectivePermissionService effective;
  private final FunctionalDepartmentScopeService scope;
  private final FunctionalPersonnelAuthority authority;

  /** 本人身份和动态路由按人员编号缓存，准入仍由认证服务逐请求执行。 */
  @Cacheable(
      cacheNames = CacheNames.IDENTITY,
      condition = "#a1 != null",
      key = "#a1 + ':u' + #a0")
  public IdentityResult identity(Long userId, String version) {
    UserEntity user = users.findById(userId).orElseThrow(BusinessException::unauthorized);
    IdentityResult result = CloneFactory.copy(new IdentityResult(), user);
    result.setEnabled(user.isEnabled());
    result.setDepartmentName(user.getDepartment().getName());
    result.setManagementLevel(authority.level(user));
    result.setRoutes(
        effective.routes(user.getId()).stream()
            .sorted(
                Comparator.comparing(RbacCatalog.Route::path)
                    .thenComparing(RbacCatalog.Route::method))
            .toList());
    result.setGlobalScope(
        scope.isGlobal(
            new CurrentIdentity(user.getId(), user.getUsername(), user.getDepartment().getId())));
    result.setDepartmentId(user.getDepartment().getId());
    return result;
  }

  /** 跨应用有效权限按人员编号缓存，应用并入与来源角色来自当前授权事实。 */
  @Cacheable(
      cacheNames = CacheNames.PERMISSIONS,
      condition = "#a1 != null",
      key = "#a1 + ':u' + #a0")
  public EffectivePermissionsResult permissions(Long userId, String version) {
    UserEntity user = users.findById(userId).orElseThrow(BusinessException::unauthorized);
    boolean global =
        scope.isGlobal(
            new CurrentIdentity(user.getId(), user.getUsername(), user.getDepartment().getId()));
    return effective.permissionOverview(user, global);
  }
}
