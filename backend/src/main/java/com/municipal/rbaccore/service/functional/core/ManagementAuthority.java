package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 管理级别和完整维护能力仅由当次加载的事实计算。 */
public final class ManagementAuthority {
  private ManagementAuthority() {}

  /** 持有角色的基础级别已经过启用过滤，空集合按普通人员处理。 */
  public static int level(List<Integer> enabledBaseLevels) {
    return enabledBaseLevels.stream().filter(Objects::nonNull)
        .mapToInt(Integer::intValue).max().orElse(1);
  }

  /** 可信根管理员可相互管理，局部管理者不触碰本人、同级或上级。 */
  public static boolean canManage(
      Long actorId, int actorLevel, boolean administrator, Long targetId, int targetLevel) {
    return administrator || (actorLevel >= 2 && !actorId.equals(targetId) && targetLevel < actorLevel);
  }

  /** 一条原始映射，保留操作路由、两个应用编号和读时启用状态。 */
  public record RouteCandidate(RbacCatalog.Route route, Long permissionApplication, Long routeApplication,
                               boolean subjectEnabled, boolean roleEnabled, boolean permissionEnabled,
                               boolean routeEnabled, boolean applicationOpen) {}

  /** 端到端授权只承认同应用且完整启用的一条来源链。 */
  public static Set<RbacCatalog.Route> effectiveRoutes(Collection<RouteCandidate> candidates) {
    return candidates.stream().filter(ManagementAuthority::effective).map(RouteCandidate::route)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 一条失效候选不能否决由另一个有效角色授予的同一路由。 */
  private static boolean effective(RouteCandidate candidate) {
    return candidate.subjectEnabled() && candidate.roleEnabled() && candidate.permissionEnabled()
        && candidate.routeEnabled() && candidate.applicationOpen()
        && candidate.permissionApplication().equals(candidate.routeApplication());
  }

  /** 同一用户必须持有登录和完整维护路由，不能合并不同用户的能力。 */
  public static boolean completeMaintainer(int level, Set<RbacCatalog.Route> routes) {
    return level == 5 && routes.contains(RbacCatalog.LOGIN_ROUTE)
        && routes.containsAll(RbacCatalog.maintenanceRoutes());
  }
}
