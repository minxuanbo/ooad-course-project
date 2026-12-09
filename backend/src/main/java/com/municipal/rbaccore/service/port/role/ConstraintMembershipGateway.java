package com.municipal.rbaccore.service.port.role;

import java.util.Map;
import java.util.Set;

/** 授权约束所需的事务内直接配置投影，组合及判定由使用方完成。 */
public interface ConstraintMembershipGateway {
  /** 员工编号到直接授予角色编号的映射。 */
  Map<Long, Set<Long>> userRoles();

  /** 角色编号到直接配置权限编号的映射。 */
  Map<Long, Set<Long>> rolePermissions();

  /** 角色编号到直接父角色编号的映射。 */
  Map<Long, Set<Long>> roleParents();
}
