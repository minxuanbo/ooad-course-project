package com.municipal.rbaccore.service.port.user;

import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;

/** 部门树及人员分页查询的共享用例。 */
public interface UserQueryUseCase {

  /** 读取全组织部门树，供人员列表筛选。 */
  java.util.List<DepartmentResult> tree(String header);

  /** 在全组织内先按指定条件筛选，再计数和分页。 */
  UserPageResult list(String header, UserQuery query);

  /** 具备独立详情读取权限时可查询全组织员工的有效权限及来源角色。 */
  EffectivePermissionsResult effectivePermissions(String header, Long id);
}
