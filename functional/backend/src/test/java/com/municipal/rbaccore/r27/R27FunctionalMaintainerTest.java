package com.municipal.rbaccore.r27;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ManagementAuthority;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 完整维护者同时具备登录、维护路由和有效五级。 */
class R27FunctionalMaintainerTest {
  /** 登录、级别和维护路由三项必须同时满足。 */
  @Test
  @DisplayName("TC-R27 拥有全部维护路由仍需登录权限和有效五级")
  void R27_requiresLoginAndLevelAlongsideMaintenance() {
    Set<RbacCatalog.Route> routes = new HashSet<>(RbacCatalog.maintenanceRoutes());
    assertThat(ManagementAuthority.completeMaintainer(5, routes)).isFalse();
    routes.add(RbacCatalog.LOGIN_ROUTE);
    assertThat(ManagementAuthority.completeMaintainer(4, routes)).isFalse();
    assertThat(ManagementAuthority.completeMaintainer(5, routes)).isTrue();
  }
}
