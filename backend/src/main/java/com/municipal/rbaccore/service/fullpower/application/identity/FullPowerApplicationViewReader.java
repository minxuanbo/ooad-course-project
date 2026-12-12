package com.municipal.rbaccore.service.fullpower.application.identity;

import com.municipal.rbaccore.service.port.cache.CacheNames;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * 满血策略的外部应用身份投影缓存。
 *
 * <p>令牌、应用启用和账号状态在调用方逐请求校验；本类只缓存按人员与应用作用域隔离的
 * 角色、短权限码和 API 映射，缓存键使用当前 MySQL 快照中的授权版本。
 */
@Component
@RequiredArgsConstructor
public class FullPowerApplicationViewReader {
  private final AuthorizationRepository authorization;
  private final ApiOperationCatalog operations;

  /** 已校验的领域事实及有效权限，供当前读事务装配响应。 */
  public record Access(AuthorizationFacts facts, Set<Permission> direct) {}

  /** 逐请求核对当前应用准入，外部登录与查询使用同一规则。 */
  public Access requireAccess(Long id, String system) {
    return check(facts(id), system, operations.loginPermission(system));
  }

  /** 同步与响应式读取使用相同的当前应用登录资格和领域授权判断。 */
  public static Access check(AuthorizationFacts facts, String system, Optional<String> loginPermission) {
    Set<Permission> direct = facts.exportedPermissions(system);
    if (direct.isEmpty()
        || loginPermission
            .filter(code -> direct.stream().noneMatch(permission -> permission.code().equals(code)))
            .isPresent())
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "该账号没有此应用的有效授权");
    return new Access(facts, direct);
  }

  /** 只缓存通过本次准入后的响应投影。 */
  @Cacheable(
      cacheNames = CacheNames.APPLICATION_IDENTITY,
      condition = "#a2 != null",
      key = "#a2 + ':u' + #a0 + ':s' + #a1")
  public ApplicationIdentityResult view(Long id, String system, String version, Access access) {
    return project(id, system, access);
  }

  /** 装配外部协议身份及独立权限核验所需的当前应用事实。 */
  public static ApplicationIdentityResult project(Long id, String system, Access access) {
    Set<Permission> direct = access.direct();
    Set<Long> ids =
        direct.stream().map(Permission::id).collect(java.util.stream.Collectors.toSet());
    Map<Role, Set<Role>> roleSources = access.facts().roleSources();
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
