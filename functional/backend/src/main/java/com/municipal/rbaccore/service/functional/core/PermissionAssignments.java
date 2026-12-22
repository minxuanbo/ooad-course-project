package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Collection;
import java.util.Set;

/** 直接权限关系的替换与委派上限根据当前应用登记事实决定。 */
public final class PermissionAssignments {
  private PermissionAssignments() {}

  /** 关联授权和当前应用状态只通过这些值参与判断。 */
  public record Permission(Long id, String application, boolean enabled, boolean applicationEnabled) {}

  /** 已授权的其他系统关系保留人工核查机会。 */
  public static boolean registered(Collection<String> existingApplications, Set<String> applications) {
    return applications.containsAll(existingApplications);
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
