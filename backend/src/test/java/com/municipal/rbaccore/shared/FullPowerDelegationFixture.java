package com.municipal.rbaccore.shared;

import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.RoleHierarchy;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import java.util.List;
import java.util.Set;

/** 满血模型角色授撤、调动与继承所需的人员和组织上下文。 */
public abstract class FullPowerDelegationFixture {
  protected final Department root =
      new Department(1L, "HQ", "总部", null, Department.Type.HEADQUARTERS, false);
  protected final Department removed =
      new Department(2L, "OLD", "旧部门", 1L, Department.Type.DEPARTMENT, true);
  protected final Role base = new Role(5L, "BASE", "基础", 5, true, Set.of());
  protected final User actor = new User(1L, "A", "", "管理员", null, null, root, true, Set.of(base));
  protected final User employee = new User(2L, "U", "", "员工", null, null, root, true, Set.of());
  protected final OrganizationFacts organization = new OrganizationFacts(1L, List.of(root));
  protected final RoleHierarchy empty = RoleHierarchy.empty();
}
