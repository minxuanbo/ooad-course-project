package com.municipal.rbaccore.service.fullpower.application.support;

import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.auth.IdentityResult;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Comparator;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * 满血策略的授权只读快照缓存入口。
 *
 * <p>调用方完成令牌、账号状态和入口准入后，本类按人员编号缓存身份与有效权限投影；
 * 缓存只依赖领域事实，写请求提交时共享版本推进使旧快照失效。
 */
@Component
@RequiredArgsConstructor
public class FullPowerAuthorizationSnapshotReader {
  private final UserRepository users;
  private final AuthorizationRepository facts;
  private final ManagementAuthorization authorization;
  private final FullPowerScope scope;
  private final ManagedApplications applications;
  private final ApplicationPermissionCatalog catalog;

  /** 本人身份和动态路由按人员编号缓存，准入仍由认证应用服务逐请求执行。 */
  @Cacheable(
      cacheNames = CacheNames.IDENTITY,
      condition = "#a1 != null",
      key = "#a1 + ':u' + #a0")
  public IdentityResult identity(Long userId, String version) {
    User user =
        users.find(new User.Key(userId)).filter(User::enabled)
            .orElseThrow(BusinessException::unauthorized);
    return identityProjection(user, scope.facts(), authorization.routes(user.id()).stream());
  }

  /** 保持两种读取路径的字段、全局范围与路由排序一致。 */
  public static IdentityResult identityProjection(
      User user, OrganizationFacts scope, Stream<RbacCatalog.Route> routes) {
    if (scope.trustedRootId() == null) throw BusinessException.scopeDenied();
    IdentityResult identity = new IdentityResult();
    identity.setId(user.id());
    identity.setUsername(user.username());
    identity.setName(user.name());
    identity.setEnabled(user.enabled());
    identity.setDepartmentName(user.department().name());
    identity.setDepartmentId(user.department().id());
    identity.setManagementLevel(user.level());
    identity.setGlobalScope(OrganizationPolicy.global(scope, user.department().id()));
    identity.setRoutes(
        routes
            .sorted(
                Comparator.comparing(RbacCatalog.Route::path)
                    .thenComparing(RbacCatalog.Route::method))
            .toList());
    return identity;
  }

  /** 跨应用有效权限按人员编号缓存，应用并入与来源角色来自当前领域事实。 */
  @Cacheable(
      cacheNames = CacheNames.PERMISSIONS,
      condition = "#a1 != null",
      key = "#a1 + ':u' + #a0")
  public EffectivePermissionsResult permissionOverview(Long userId, String version) {
    AuthorizationFacts factsForUser =
        facts.facts(new User.Key(userId)).orElseThrow(BusinessException::unauthorized);
    boolean global =
        OrganizationPolicy.global(scope.facts(), factsForUser.user().department().id());
    return FullPowerResults.permissionOverview(
        factsForUser, applications.codes(), catalog, global);
  }
}
