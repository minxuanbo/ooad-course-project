package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对有效授权链及当前账号状态对受控操作的影响。 */
class R05AuthorizationMappingBoundaryTest extends AuthorizationFactsFixture {
  /** 任何一条映射失效均不得导出API短码，菜单无映射仍能表达资格。 */
  @Test
  @DisplayName("TC-R05 跨系统和停用系统映射不能贡献路由或导出短码")
  void R05_rejectsForeignAndDisabledApplicationMappings() {
    ApiResource valid = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/items"), true);
    ApiResource foreign = new ApiResource(2L, other, new ApiResource.Route("GET", "/foreign"), true);
    ApiResource stopped = new ApiResource(3L, new ApplicationSystem(3L, "stopped", "停用", false),
        new ApiResource.Route("GET", "/stopped"), true);
    Permission readable = permission(1L, rbac, Set.of(valid));
    Permission polluted = permission(2L, rbac, Set.of(foreign));
    Permission inactive = permission(3L, rbac, Set.of(stopped));
    AuthorizationFacts facts = facts(true, root, Set.of(readable, polluted, inactive));
    assertEquals(Set.of(valid.route()), AuthorizationPolicy.routes(facts));
    assertEquals(Set.of(readable), ApplicationAuthorizationPolicy.exported(facts, "rbac"));
    assertTrue(AuthorizationPolicy.directPermissions(new AuthorizationFacts(facts.user().disable())).isEmpty());
    assertTrue(AuthorizationPolicy.activeRbac(readable));
    assertFalse(AuthorizationPolicy.activeRbac(permission(4L, other, Set.of())));
    assertTrue(rbac.isRbac());
    assertFalse(other.isRbac());
  }
}
