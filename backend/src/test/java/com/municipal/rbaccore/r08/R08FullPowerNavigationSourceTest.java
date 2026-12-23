package com.municipal.rbaccore.r08;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerResults;
import com.municipal.rbaccore.service.fullpower.domain.model.ApiResource;
import com.municipal.rbaccore.shared.FullPowerPermissionBoundaryFixture;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 人员菜单摘要必须有同方法且同模板的有效读取映射。 */
class R08FullPowerNavigationSourceTest extends FullPowerPermissionBoundaryFixture {
  private static final String ROLE_LIST = "/api/roles";

  /** 旧读取项只有映射到准确的方法和模板时才具有对应菜单。 */
  @Test
  @DisplayName("TC-R08 有效权限摘要不把同路径写接口或其他路径读接口当成人员菜单")
  void R08_requiresExactReadRouteForNavigation() {
    ApiResource create = new ApiResource(4L, rbac, new ApiResource.Route("POST", USERS), true);
    ApiResource roles = new ApiResource(5L, rbac, new ApiResource.Route("GET", ROLE_LIST), true);
    assertThat(menuOf(Set.of(create, roles))).isNull();
    assertThat(menuOf(Set.of(read))).isEqualTo("rbac.workspace");
  }

  /** 只读取对外展示的导航菜单，不调用内部映射函数。 */
  private String menuOf(Set<ApiResource> apis) {
    return FullPowerResults.permissionOverview(
            facts(Set.of(permission(rbac, apis))),
            Set.of("rbac"),
            org.mockito.Mockito.mock(ApplicationPermissionCatalog.class),
            true)
        .permissions()
        .getFirst()
        .getNavigationMenu();
  }
}
