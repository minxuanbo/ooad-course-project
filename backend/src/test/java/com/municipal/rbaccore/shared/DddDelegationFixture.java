package com.municipal.rbaccore.shared;

import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import java.util.List;
import java.util.Set;

/** 部门经理及同部门员工在同一组织目录中的任职角色。 */
public abstract class DddDelegationFixture {
  protected final Department root =
      new Department(1L, "HQ", "总部", null, Department.Type.HEADQUARTERS, false);
  protected final Department own =
      new Department(2L, "RD", "研发部", 1L, Department.Type.DEPARTMENT, false);
  protected final OrganizationFacts organization = new OrganizationFacts(1L, List.of(root, own));
  protected final Role manager = new Role(1L, "LEADER", "部门经理", 3, true, Set.of());
  protected final User actor = new User(1L, "A", "", "经理", null, null, own, true, Set.of(manager));
  protected final User employee = new User(2L, "B", "", "员工", null, null, own, true, Set.of());
}
