package com.municipal.rbaccore.service.port.cache;

/** 集中登记允许缓存的只读结果命名空间，避免键前缀散落业务代码。 */
public final class CacheNames {
  /** 管理端本人身份与导航路由。 */
  public static final String IDENTITY = "rbac-identity";

  /** 管理端本人跨应用有效权限。 */
  public static final String PERMISSIONS = "rbac-permissions";

  /** 外部应用身份投影与短权限码。 */
  public static final String APPLICATION_IDENTITY = "rbac-application-identity";

  private CacheNames() {}
}
