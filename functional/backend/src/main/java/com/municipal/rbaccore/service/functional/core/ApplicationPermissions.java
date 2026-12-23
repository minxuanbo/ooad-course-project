package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** 计算外部应用可见权限、准入和 API 权限短码，只使用不可变投影。 */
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

  /** 保留每个授权来源的直接权限编号。 */
  public record Contribution(Set<Long> permissionIds) {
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
    Map<String, List<Route>> routes = visible.stream().collect(Collectors.toUnmodifiableMap(
        Permission::code, permission -> permission.mappings().stream().map(Mapping::route)
            .sorted(Comparator.comparing(Route::method).thenComparing(Route::path)).toList()));
    return new ApplicationIdentityResult(user.toString(), roles,
        visible.stream().map(Permission::code).distinct().sorted().toList(), system, routes);
  }

  /** 取目标目录和已验证投影的交集，不读取仓储或请求上下文。 */
  public static List<String> apiCodes(List<String> visible, Set<String> registered) {
    return visible.stream().filter(registered::contains).distinct().sorted().toList();
  }

  /** 应用只暴露对此应用存在可见权限的实际贡献者。 */
  private static boolean contributes(Contribution source, Set<Long> visibleIds) {
    return source.permissionIds().stream().anyMatch(visibleIds::contains);
  }

  /** 空结果表示当前应用未登记操作。只有已登记的操作才能产生允许或拒绝记录。 */
  public static Optional<Boolean> operation(List<String> visible, Set<String> registered, String code) {
    return registered.contains(code) ? Optional.of(visible.contains(code)) : Optional.empty();
  }
}
