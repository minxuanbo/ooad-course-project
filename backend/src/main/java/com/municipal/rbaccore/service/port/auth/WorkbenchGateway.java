package com.municipal.rbaccore.service.port.auth;

import java.util.Set;

/** 将已验证角色来源的权限编号与已登记的登录资格做批量匹配。 */
public interface WorkbenchGateway {
  /** 本人成功登录独立于目录分页，不能扩展当前准入范围。 */
  WorkbenchResult read(Long userId, String position, Set<Long> permissionIds, WorkbenchQuery query);
}
