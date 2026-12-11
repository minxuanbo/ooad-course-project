package com.municipal.rbaccore.service.fullpower.domain.collaboration;

import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.RoleHierarchy;
import java.util.Set;

/** 角色和人员聚合在根锁内使用的只读跨聚合协作。 */
public interface RoleCatalog {
  /** 只返回真实存在的所选角色，聚合自行判定缺项。 */
  Set<Role> select(Role.Selection selection);

  /** 角色防环使用全部实际父关系，含停用角色。 */
  RoleHierarchy hierarchy();

  /** 人员授予只需要所选角色可达的父链和权限。 */
  RoleHierarchy hierarchyFor(Role.Selection selection);
}
