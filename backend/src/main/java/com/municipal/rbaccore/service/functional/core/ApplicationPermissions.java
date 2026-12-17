package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog.Operation;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 计算外部应用可见权限、准入和操作门禁，只使用不可变投影。 */
public final class ApplicationPermissions {
  private ApplicationPermissions() {}

  /** 同应用且启用的路由才有资格参与外部授权。 */
  public record Mapping(Route route, boolean activeInApplication) {}

  /** 权限短码的实际映射输入，API 类型至少要求一个映射。 */
  public record Permission(Long id, String code, boolean applicationActive,
                           boolean api, List<Mapping> mappings) {
    /** 固定本次权限及关联快照。 */
    public Permission {
      mappings = List.copyOf(mappings);
    }
  }

  /** 只包含授权来源计算需要的角色编码和直接权限编号。 */
  public record Contribution(String role, Set<Long> permissionIds) {
    /** 继承分组不能写入已载入的权限关系。 */
    public Contribution {
      permissionIds = Set.copyOf(permissionIds);
    }
  }

  /** 一个直接持有角色及其当前确实适用的来源。 */
  public record Grant(String assignedRole, List<Contribution> contributors) {
    /** 保留每条可贡献的继承来源。 */
    public Grant {
      contributors = List.copyOf(contributors);
    }
  }

  /** 任何停用或异应用的映射都会使整个相应短码不可导出。 */
  public static List<Permission> visible(List<Permission> candidates) {
    return candidates.stream().filter(Permission::applicationActive)
        .filter(permission -> !permission.api() || !permission.mappings().isEmpty())
        .filter(permission -> permission.mappings().stream().allMatch(Mapping::activeInApplication))
        .toList();
  }

  /** 已配置明确登录短码时仍须命中该短码。 */
  public static boolean admits(List<Permission> visible, Optional<String> loginCode) {
    return !visible.isEmpty() && (loginCode.isEmpty()
        || visible.stream().anyMatch(permission -> loginCode.get().equals(permission.code())));
  }

  /** 投影保留登录用户、权限来源和当前应用的实际路由。 */
  public static ApplicationIdentityResult project(
      Long user, String system, List<Permission> visible, List<Grant> grants) {
    Set<Long> visibleIds = visible.stream().map(Permission::id).collect(Collectors.toUnmodifiableSet());
    List<String> roles = grants.stream()
        .filter(grant -> grant.contributors().stream().anyMatch(source -> contributes(source, visibleIds)))
        .map(Grant::assignedRole).distinct().sorted().toList();
    Set<String> operationRoles = Stream.concat(roles.stream(),
        grants.stream().flatMap(grant -> grant.contributors().stream())
            .filter(source -> contributes(source, visibleIds)).map(Contribution::role))
        .collect(Collectors.toUnmodifiableSet());
    Map<String, List<Route>> routes = visible.stream().collect(Collectors.toUnmodifiableMap(
        Permission::code, permission -> permission.mappings().stream().map(Mapping::route)
            .sorted(Comparator.comparing(Route::method).thenComparing(Route::path)).toList()));
    return new ApplicationIdentityResult(user.toString(), roles,
        visible.stream().map(Permission::code).distinct().sorted().toList(), system, routes, operationRoles);
  }

  /** 取目标目录和已验证投影的交集，不读取仓储或请求上下文。 */
  public static List<String> apiCodes(List<String> visible, Set<String> registered) {
    return visible.stream().filter(registered::contains).distinct().sorted().toList();
  }

  /** 全局门禁不替代课程业务系统的对象级授权。 */
  public static boolean allowsOperation(ApplicationIdentityResult identity, Operation operation) {
    boolean gated = operation.requiresPermission() && (operation.permissionRoles().isEmpty()
        || identity.operationRoleCodes().stream().anyMatch(operation.permissionRoles()::contains));
    return !gated || identity.allowsRoute(operation.method(), operation.path());
  }

  /** 应用只暴露对此应用存在可见权限的实际贡献者。 */
  private static boolean contributes(Contribution source, Set<Long> visibleIds) {
    return source.permissionIds().stream().anyMatch(visibleIds::contains);
  }
}
