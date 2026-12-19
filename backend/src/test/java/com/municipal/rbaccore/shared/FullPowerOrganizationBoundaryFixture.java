package com.municipal.rbaccore.shared;

import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import java.util.Set;

/** 满血组织范围测试共用的总部、下级部门与任职事实。 */
public abstract class FullPowerOrganizationBoundaryFixture {
  protected final Department root =
      new Department(1L, "HQ", "总部", null, Department.Type.HEADQUARTERS, false);
  protected final Department own =
      new Department(2L, "RD", "研发部", 1L, Department.Type.DEPARTMENT, false);
  protected final Department project =
      new Department(3L, "PROJ", "项目", 2L, Department.Type.PROJECT, false);
  protected final User leader =
      new User(
          5L,
          "L",
          "",
          "部门负责人",
          null,
          null,
          own,
          true,
          Set.of(new Role(10L, "LEADER", "部门经理", 3, true, Set.of())));
}
