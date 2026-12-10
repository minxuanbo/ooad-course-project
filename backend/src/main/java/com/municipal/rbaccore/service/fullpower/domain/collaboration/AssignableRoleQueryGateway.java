package com.municipal.rbaccore.service.fullpower.domain.collaboration;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import java.util.Set;

/** 根据委派上下文分页列出候选，实际授予仍执行人员聚合的规则。 */
public interface AssignableRoleQueryGateway {
  /** 筛选和分页使用同一条件，以保证总数和页内容一致。 */
  DomainPage<Role> candidates(Criteria criteria);

  /** 角色级别、计划权限和组织范围来自当前操作者。 */
  record Criteria(
      int level,
      boolean customPermitted,
      Set<Long> allowedPermissionIds,
      String q,
      int page,
      int size,
      Set<String> systemCodes,
      Set<Long> manageableOwnerIds,
      Set<Long> targetAncestorIds,
      Long targetDepartmentId) {
    /** 隔离调用者集合，保持查询条件稳定。 */
    public Criteria {
      allowedPermissionIds = Set.copyOf(allowedPermissionIds);
      systemCodes = Set.copyOf(systemCodes);
      manageableOwnerIds = Set.copyOf(manageableOwnerIds);
      targetAncestorIds = Set.copyOf(targetAncestorIds);
    }
  }
}
