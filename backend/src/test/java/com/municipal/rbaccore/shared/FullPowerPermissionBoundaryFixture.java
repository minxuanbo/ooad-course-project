package com.municipal.rbaccore.shared;

import com.municipal.rbaccore.service.fullpower.domain.model.ApiResource;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Department;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import java.util.Set;

/** 同应用、外部应用与人员权限来源的领域快照。 */
public abstract class FullPowerPermissionBoundaryFixture {
  protected static final String USERS = "/api/users";
  protected final ApplicationSystem rbac = new ApplicationSystem(1L, "rbac", "权限", true);
  protected final ApplicationSystem disabled = rbac.revise(null, false, null);
  protected final ApplicationSystem pending =
      rbac.revise(null, null, ApplicationSystem.Connection.PENDING);
  protected final ApplicationSystem external = new ApplicationSystem(2L, "course", "课程", true);
  protected final ApiResource read =
      new ApiResource(1L, rbac, new ApiResource.Route("GET", USERS), true);
  protected final ApiResource foreign =
      new ApiResource(2L, external, new ApiResource.Route("POST", USERS), true);

  /** 使用当前应用真实归属建立读取权限，允许模拟关联侧读取到的停用状态。 */
  protected Permission permission(ApplicationSystem system, Set<ApiResource> apis) {
    return new Permission(
        10L, system, null, "rbac.users.read", "读取人员", Permission.Type.API, true, apis);
  }

  /** 为一个直接授予的角色组装最小人员快照。 */
  protected AuthorizationFacts facts(Set<Permission> permissions) {
    Department root = new Department(1L, "HQ", "总部", null, Department.Type.HEADQUARTERS, false);
    Role role = new Role(1L, "READER", "读者", null, true, permissions);
    return new AuthorizationFacts(
        new User(1L, "U", "", "员工", null, null, root, true, Set.of(role)));
  }
}
