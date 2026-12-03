package com.municipal.rbaccore.service.port.security;

/** 管理预检与全局范围校验的共享用例。 */
public interface ManagementAccessUseCase {

  /** 检查实际API和可信共同根，返回本次校验通过的操作人。 */
  CurrentIdentity require(String header);
}
