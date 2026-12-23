package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.security.RbacCatalog;

/** 应用变更前需满足的条件。外层按顺序检查操作者、存量配置和地址。 */
public record ApplicationUpdate(boolean requiresAdministrator, boolean verifyConfiguration,
                                boolean invalidEntry) {

  /** 空字符串表示清除地址，省略字段保留原地址。显式启用才需要复核已保存的配置。 */
  public static ApplicationUpdate plan(String system, Boolean enabled, String entry) {
    boolean external = !RbacCatalog.SYSTEM_CODE.equals(system);
    boolean verify = external && Boolean.TRUE.equals(enabled);
    return new ApplicationUpdate(verify || (external && entry != null), verify, !external && entry != null);
  }
}
