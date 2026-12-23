package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.bootstrap.InitialRole;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 初始化的授权模板只计算一次，后续运维调整不重新套用。 */
public final class InitialGrants {
  private InitialGrants() {}

  /** 普通员工无后台授权，管理岗补齐人员权限的父菜单，系统管理员取得完整目录。 */
  public static List<String> codes(InitialRole role, Set<String> menus, Set<String> resources) {
    if (role == InitialRole.EMPLOYEE) return List.of();
    boolean all = role == InitialRole.SYSTEM_ADMIN;
    Set<String> result = new LinkedHashSet<>();
    if (all) result.addAll(menus);
    for (String code : resources) {
      if (all || RbacCatalog.PERSONNEL.contains(code)) {
        result.add(code);
        String parent = RbacCatalog.parentCode(code);
        if (parent != null && menus.contains(parent)) result.add(parent);
      }
    }
    return List.copyOf(result);
  }
}
