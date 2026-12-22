package com.municipal.rbaccore.r27;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.functional.role.FunctionalRoleGraph;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleHierarchyService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对角色继承的读写准入。 */
class R27FunctionalParentGateTest extends FunctionalOrganizationFixture {
  private static final String PARENTS = "/api/roles/{id}/parents";

  /** 缺少路由时继承读取和全局写入均在变更前拒绝。 */
  @Test
  @DisplayName("TC-R27 缺少路由时继承读取和全局写入均在变更前拒绝")
  void R27_parentGate() {
    FunctionalGlobalManagementAccess access =
        new FunctionalGlobalManagementAccess(auth, requests, permissions, scope, writes);
    FunctionalRoleHierarchyService service =
        new FunctionalRoleHierarchyService(roles, access, authority, auth, permissions, requests);
    when(requests.operation()).thenReturn(null);
    assertCode("SESSION_INVALID", () -> service.checkTarget(HEADER, false));
    assertCode("SESSION_INVALID", () -> access.require(HEADER));
    when(requests.operation()).thenReturn(new RequestContext.Operation("PUT", PARENTS));
    assertEquals("完成", access.write(HEADER, () -> "完成"));
    base.setEnabled(false);
    assertTrue(FunctionalRoleGraph.excludedCandidates(List.of(base), role -> false).isEmpty());
  }
}
