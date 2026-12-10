package com.municipal.rbaccore.service.port.cache;

/** 读取当前授权事务可见的缓存版本。 */
public interface AuthorizationVersion {
  /** 缓存停用时返回 null，调用方直接装配投影。 */
  String current();
}
