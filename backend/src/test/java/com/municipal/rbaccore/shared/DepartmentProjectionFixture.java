package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.support.DddDepartmentView;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import java.util.List;
import java.util.Set;

/** DDD 部门投影测试共用的组织节点和请求能力。 */
public abstract class DepartmentProjectionFixture {
  protected static final Route CREATE = new Route("POST", "/api/departments");
  protected static final Route EDIT = new Route("PATCH", "/api/departments/{id}");
  protected static final Route DELETE = new Route("DELETE", "/api/departments/{id}");
  protected final Department root = new Department(1L, "root", "总公司", null, Department.Type.HEADQUARTERS, false);
  protected final Department child = new Department(2L, "child", "部门", 1L, Department.Type.DEPARTMENT, false);
  protected final Department project = new Department(3L, "project", "项目", 2L, Department.Type.PROJECT, false);

  /** 统计事实包含当前用户一次，空子节点只依赖明确的占用事实。 */
  protected DddDepartmentView view(Long own, Set<Route> routes) {
    UserRepository users = mock(UserRepository.class);
    when(users.statistics(any())).thenReturn(new OrganizationFacts.Statistics(1, 1,
        List.of(new OrganizationFacts.Count(own, 1))));
    ManagementAuthorization authorization = mock(ManagementAuthorization.class);
    when(authorization.routes(1L)).thenReturn(routes);
    return new DddDepartmentView(users, authorization);
  }

  /** 管理级别只由启用基础角色贡献，不用角色名称伪造级别。 */
  protected User person(Department department, int level) {
    Role role = new Role(1L, "base", "基础角色", level, true, Set.of());
    return new User(1L, "sample", "not-used", "示例", null, null, department, true, Set.of(role));
  }
}
