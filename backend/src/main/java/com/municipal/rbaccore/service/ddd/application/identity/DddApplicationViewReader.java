package com.municipal.rbaccore.service.ddd.application.identity;

import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.ddd.domain.model.policy.ApplicationAuthorizationPolicy;
import com.municipal.rbaccore.service.ddd.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * DDD 策略的外部应用身份投影缓存。
 *
 * <p>令牌、应用启用和账号状态在调用方逐请求校验；本类只缓存按人员与应用作用域隔离的
 * 角色、短权限码和 API 映射，写请求提交后共享版本推进使快照失效。
 */
@Component
@RequiredArgsConstructor
public class DddApplicationViewReader {
  private final AuthorizationRepository authorization;
  private final ApiOperationCatalog operations;

  /** 应用身份投影按人员编号和应用短码缓存，避免每个外部请求重建领域授权链。 */
  @Cacheable(
      cacheNames = CacheNames.APPLICATION_IDENTITY,
      key = "@cacheVersion.current() + ':u' + #a0 + ':s' + #a1")
  public ApplicationIdentityResult view(Long id, String system) {
    AuthorizationFacts facts = facts(id);
    Set<Permission> direct = ApplicationAuthorizationPolicy.exported(facts, system);
    if (direct.isEmpty()
        || operations
            .loginPermission(system)
            .filter(code -> direct.stream().noneMatch(permission -> permission.code().equals(code)))
            .isPresent())
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "该账号没有此应用的有效授权");
    Set<Long> ids =
        direct.stream().map(Permission::id).collect(java.util.stream.Collectors.toSet());
    Map<Role, Set<Role>> roleSources = facts.roleSources();
    List<String> roles =
        roleSources.entrySet().stream()
            .filter(
                entry ->
                    entry.getValue().stream()
                        .flatMap(source -> source.permissions().stream())
                        .anyMatch(permission -> ids.contains(permission.id())))
            .map(entry -> entry.getKey().code())
            .distinct()
            .sorted()
            .toList();
    Map<String, List<RbacCatalog.Route>> apiFacts =
        direct.stream()
            .collect(
                java.util.stream.Collectors.toUnmodifiableMap(
                    Permission::code,
                    permission ->
                        permission.apis().stream()
                            .map(
                                api ->
                                    new RbacCatalog.Route(api.route().method(), api.route().path()))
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
                        source.permissions().stream()
                            .anyMatch(permission -> ids.contains(permission.id())))
                .map(Role::code)
                .forEach(operationRoles::add));
    return new ApplicationIdentityResult(
        id.toString(),
        roles,
        direct.stream().map(Permission::code).sorted().toList(),
        system,
        apiFacts,
        operationRoles);
  }

  /** 领域事实始终来自当前账号，缓存只保存已经计算好的投影。 */
  private AuthorizationFacts facts(Long id) {
    return authorization.facts(new User.Key(id)).orElseThrow(BusinessException::unauthorized);
  }
}
