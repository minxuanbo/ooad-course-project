package com.municipal.rbaccore.service.port.department;

/** 维护部门的角色可用关系，复用部门修改所需的正式操作权限。 */
public interface DepartmentRoleUseCase {
  /** 配置当前节点的角色资格并在根锁后复核既有分配。 */
  void setAvailability(String header, Long departmentId, Long roleId, boolean allowed);
}
