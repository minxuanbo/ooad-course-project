package com.municipal.rbaccore.r05;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ManagementAuthority;
import com.municipal.rbaccore.service.functional.core.ManagementAuthority.RouteCandidate;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 直接验证独立函数式管理授权如何将原始映射组合成有效路由。 */
class R05FunctionalManagementRouteTest {
  private static final String USERS_PATH = "/api/users";

  /** 任何单点停用或应用错配都使该授权来源失效。 */
  @Test
  @DisplayName("TC-R05 函数式管理门禁要求同应用且完整启用")
  void R05_InactiveAndCrossApplicationRelationsDoNotGrantAccess() {
    Route route = new Route("GET", USERS_PATH);
    List<RouteCandidate> rejected = List.of(
        new RouteCandidate(route, 1L, 2L, true, true, true, true, true),
        new RouteCandidate(route, 1L, 1L, false, true, true, true, true),
        new RouteCandidate(route, 1L, 1L, true, false, true, true, true),
        new RouteCandidate(route, 1L, 1L, true, true, false, true, true),
        new RouteCandidate(route, 1L, 1L, true, true, true, false, true),
        new RouteCandidate(route, 1L, 1L, true, true, true, true, false));
    assertThat(ManagementAuthority.effectiveRoutes(rejected)).isEmpty();
  }

  /** 同一路由的另一允许来源仍有效，重复映射不产生重复权限。 */
  @Test
  @DisplayName("TC-R05 仍有任一有效来源时函数式管理权限保留")
  void R05_EffectiveSourcesCombineWithOr() {
    Route route = new Route("GET", USERS_PATH);
    RouteCandidate enabled = new RouteCandidate(route, 1L, 1L, true, true, true, true, true);
    RouteCandidate disabled = new RouteCandidate(route, 1L, 1L, true, false, true, true, true);
    assertThat(ManagementAuthority.effectiveRoutes(List.of(disabled, enabled, enabled))).containsExactly(route);
  }
}
