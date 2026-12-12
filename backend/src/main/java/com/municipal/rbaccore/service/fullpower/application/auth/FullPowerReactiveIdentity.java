package com.municipal.rbaccore.service.fullpower.application.auth;

import com.municipal.rbaccore.service.fullpower.application.identity.FullPowerApplicationViewReader;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerAuthorizationSnapshotReader;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.read.ReactiveIdentityCache;
import com.municipal.rbaccore.service.fullpower.read.ReactiveIdentitySource;
import com.municipal.rbaccore.service.port.auth.IdentityResult;
import com.municipal.rbaccore.service.port.auth.ReactiveIdentityUseCase;
import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/** 编排身份准入、当前事实及版本化投影，不在响应式调用中访问同步仓储。 */
@RequiredArgsConstructor
public class FullPowerReactiveIdentity implements ReactiveIdentityUseCase {
  private final IdentityTokenStore tokens;
  private final ReactiveIdentitySource source;
  private final ReactiveIdentityCache cache;

  /** 管理令牌只用于 RBAC，管理入口资格仍来自满血版领域角色链。 */
  @Override
  public Mono<IdentityResult> management(String header, RequestIdentity request) {
    return Mono.defer(() -> {
      Long id = tokens.requireForSystem(header, RbacCatalog.SYSTEM_CODE);
      return source.snapshot(active(id, request).flatMap(facts -> {
        Set<RbacCatalog.Route> routes = facts.managementRoutes().stream()
            .map(route -> new RbacCatalog.Route(route.method(), route.path()))
            .collect(Collectors.toUnmodifiableSet());
        if (!routes.contains(RbacCatalog.LOGIN_ROUTE)) {
          return Mono.error(new BusinessException(
              403, "MANAGEMENT_ACCESS_DENIED", "该账号没有有效的RBAC登录权限"));
        }
        return cached(CacheNames.IDENTITY, ":u" + id, IdentityResult.class, () ->
            source.organization().switchIfEmpty(Mono.error(BusinessException::scopeDenied))
                .map(scope -> FullPowerAuthorizationSnapshotReader.identityProjection(
                    facts.user(), scope, routes.stream())));
      }));
    });
  }

  /** 当前应用和登录资格在缓存查询之前从同一个 MySQL 快照确认。 */
  @Override
  public Mono<ApplicationIdentityResult> external(String header, RequestIdentity request) {
    return Mono.defer(() -> {
      String system = tokens.system(header);
      if (RbacCatalog.SYSTEM_CODE.equals(system)) return Mono.error(BusinessException.unauthorized());
      return source.snapshot(source.application(system)
          .switchIfEmpty(Mono.error(() -> new BusinessException(
              403, "APPLICATION_ACCESS_DENIED", "应用未登记或未启用")))
          .flatMap(application -> {
            request.application(system);
            Long id = tokens.requireForSystem(header, system);
            return active(id, request).flatMap(facts -> {
              FullPowerApplicationViewReader.Access access = FullPowerApplicationViewReader.check(
                  facts, system, Optional.ofNullable(application.loginPermission()));
              return cached(CacheNames.APPLICATION_IDENTITY, ":u" + id + ":s" + system,
                  ApplicationIdentityResult.class,
                  () -> Mono.fromSupplier(() -> FullPowerApplicationViewReader.project(id, system, access)));
            });
          }));
    });
  }

  /** 停用账号在读取缓存前拒绝。 */
  private Mono<AuthorizationFacts> active(Long id, RequestIdentity request) {
    return source.facts(id).filter(facts -> facts.user().enabled())
        .switchIfEmpty(Mono.error(BusinessException::unauthorized))
        .doOnNext(facts -> {
          User actor = facts.user();
          request.actor(actor.id(), actor.username());
        });
  }

  /** 版本不存在时按当前快照返回，不生成无版本的缓存。 */
  private <T> Mono<T> cached(String namespace, String scope, Class<T> type, Supplier<Mono<T>> origin) {
    if (!cache.enabled()) return Mono.defer(origin);
    return source.version().flatMap(version -> cache.read(namespace, version + scope, type, origin))
        .switchIfEmpty(Mono.defer(origin));
  }
}
