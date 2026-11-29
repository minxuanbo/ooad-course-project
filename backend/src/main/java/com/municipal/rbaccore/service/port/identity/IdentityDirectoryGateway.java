package com.municipal.rbaccore.service.port.identity;

import java.util.Optional;

/** 外部身份目录的复杂读取投影，应用授权由两套业务服务分别完成。 */
public interface IdentityDirectoryGateway {
  /** 读取未删除部门的最小投影，供入口校验根节点和目标是否存在。 */
  Optional<ApplicationDepartmentResult> department(Long id);

  /** 给定父级时查直属子节点，否则查指定根节点，搜索和分页条件一致。 */
  ApplicationDirectoryPage<ApplicationDepartmentResult> departments(
      Long rootId, Long parentId, String keyword, int page, int pageSize);

  /** 只查询指定部门直属人员，不隐式展开整个子树。 */
  ApplicationDirectoryPage<ApplicationDepartmentUserResult> users(
      Long departmentId, String keyword, int page, int pageSize);
}
