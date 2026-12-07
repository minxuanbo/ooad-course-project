package com.municipal.rbaccore.service.port.role;

import java.util.List;

/** 查询一个角色的来源并原子替换其直接父角色。 */
public interface RoleHierarchyUseCase {
  /** 解析写入请求前检查层级配置资格。 */
  void checkTarget(String header, boolean write);

  /** 返回当前直接父角色和可达的父角色目录。 */
  RoleHierarchyResult parents(String header, Long id);

  /** 在同一事务保存完整直接父角色列表。 */
  RoleHierarchyResult replaceParents(String header, Long id, List<Long> ids);
}
