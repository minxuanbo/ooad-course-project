package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** 直接权限关系的替换与委派上限根据当前应用登记事实决定。 */
public final class PermissionAssignments {
  private PermissionAssignments() {}

  /** 空映射表示清空。任何编号缺失或跨应用关联都使整组请求无效。 */
  public static Optional<Set<Long>> mapping(Long system, List<Long> requested, Map<Long, Long> owners) {
    Set<Long> ids = Set.copyOf(requested);
    if (requested.size() != owners.size() || !owners.keySet().equals(ids)
        || !owners.values().stream().allMatch(system::equals)) {
      return Optional.empty();
    }
    return Optional.of(ids);
  }

  /** 关联授权和当前应用状态只通过这些值参与判断。 */
  public record Permission(Long id, String application, boolean enabled, boolean applicationEnabled) {}

  /** 已授权的其他系统关系保留人工核查机会。 */
  public static boolean registered(Collection<String> existingApplications, Set<String> applications) {
    return applications.containsAll(existingApplications);
  }

  /** 空计划表示拒绝，计划内的空集合表示合法清空。不能用数量相等替代编号核对。 */
  public static Optional<Set<Long>> replacement(
      List<Long> requested, List<Permission> selected, Set<String> applications) {
    Set<Long> ids = selected.stream().map(Permission::id).collect(Collectors.toUnmodifiableSet());
    if (!validReplacement(requested.size(), selected, applications)
        || !ids.equals(Set.copyOf(requested))) {
      return Optional.empty();
    }
    return Optional.of(ids);
  }

  /** 只能整体保存全部已知、启用且属于登记应用的权限。 */
  public static boolean validReplacement(int requested, Collection<Permission> selected, Set<String> applications) {
    return selected.size() == requested
        && selected.stream().allMatch(permission -> isGrantable(permission, applications));
  }

  /** 委派只比较当前已登记且实际需要覆盖的计划授权。 */
  public static boolean withinSubset(
      Collection<Permission> selected, Set<Long> ownPermissions, Set<String> applications) {
    return selected.stream().allMatch(permission -> applications.contains(permission.application())
        && (!permission.enabled() || !rbacAvailable(permission) || ownPermissions.contains(permission.id())));
  }

  /** 外部停用应用允许配置，RBAC 自身停用项不可作为有效维护能力。 */
  private static boolean rbacAvailable(Permission permission) {
    return !RbacCatalog.SYSTEM_CODE.equals(permission.application()) || permission.applicationEnabled();
  }

  /** 权限本身必须启用，且属于当前已登记可配应用。 */
  private static boolean isGrantable(Permission permission, Set<String> applications) {
    return permission.enabled() && rbacAvailable(permission)
        && applications.contains(permission.application());
  }
}
