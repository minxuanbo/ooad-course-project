package com.municipal.rbaccore.service.port.identity;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 从当前应用取登录资格与 API 权限编码。 */
public interface ApplicationPermissionCatalog {
  /** 同一应用内已登记的 API 权限短码，包括停用项。 */
  Set<String> apiCodes(String system);

  /** 批量读取本页应用的入口，避免逐项查库。 */
  Map<Long, String> entryUrls(Collection<Long> ids);

  /** 返回外部应用的登录资格编码。 */
  Optional<String> loginPermission(String system);

  /** 权限目录使用固定的管理准入编码或外部应用已保存的登录配置。 */
  default Optional<String> loginCodeFor(String system) {
    return RbacCatalog.SYSTEM_CODE.equals(system)
        ? Optional.of(RbacCatalog.LOGIN_CODE)
        : loginPermission(system);
  }
}
