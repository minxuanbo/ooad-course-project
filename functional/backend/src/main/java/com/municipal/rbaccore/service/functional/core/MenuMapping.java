package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Set;

/** 判断基础读取是否已由菜单完整授权，独立操作仍须单独展示。 */
public final class MenuMapping {
  private MenuMapping() {}

  /** 按编号核对映射，按方法排除写操作。 */
  public record Api(Long id, String method) {}

  /** 先用权限目录预判，避免为无关节点加载接口集合。 */
  public static boolean candidate(PermissionType parent, boolean enabled, String menu,
                                  PermissionType type, String code) {
    return parent == PermissionType.MENU && enabled && type == PermissionType.BUTTON
        && RbacCatalog.isMenuBaseRead(code, menu);
  }

  /** 至少包含一个接口，且所有接口都已在菜单下授权。 */
  public static boolean covers(Set<Long> menu, List<Api> mappings) {
    return !mappings.isEmpty() && mappings.stream()
        .allMatch(api -> "GET".equals(api.method()) && menu.contains(api.id()));
  }
}
