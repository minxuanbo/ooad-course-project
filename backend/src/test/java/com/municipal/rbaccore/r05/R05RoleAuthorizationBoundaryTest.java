package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.application.support.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.role.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.shared.RoleBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对有效授权链及当前账号状态对受控操作的影响。 */
class R05RoleAuthorizationBoundaryTest extends RoleBoundaryFixture {
  /** 损坏组织环在祖先读取时终止，待接入两端都不能贡献实际路由。 */
  @Test
  @DisplayName("TC-R05 损坏祖先链和PENDING应用均失败关闭")
  void R05_cyclesAndPendingApisCannotCreateAuthority() {
    OrganizationFacts cycle = new OrganizationFacts(1L, List.of(department(1L, 2L, false), child));
    assertEquals(Set.of(1L, 2L), OrganizationPolicy.ancestors(cycle, 2L));
    ApplicationSystem connected = new ApplicationSystem(1L, "rbac", "权限", true);
    ApplicationSystem pending =
        new ApplicationSystem(1L, "rbac", "权限", true, ApplicationSystem.Connection.PENDING);
    for (boolean pendingPermission : List.of(true, false)) {
      ApiResource api =
          new ApiResource(
              1L,
              pendingPermission ? connected : pending,
              new ApiResource.Route("GET", "/items"),
              true);
      Permission permission =
          new Permission(
              1L,
              pendingPermission ? pending : connected,
              null,
              "read",
              "读取",
              Permission.Type.API,
              true,
              Set.of(api));
      User user = user(root, Set.of(new Role(1L, "base", "基础", 5, true, Set.of(permission))));
      assertTrue(AuthorizationPolicy.routes(new AuthorizationFacts(user)).isEmpty());
    }
  }
}
