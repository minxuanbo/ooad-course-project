package com.municipal.rbaccore.r11;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.user.AssignableRoleQuery;
import com.municipal.rbaccore.service.port.user.ReplaceUserRolesCommand;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的同级保护同时限制可授查询和实际授予。 */
class R11FunctionalPeerProtectionTest extends FunctionalOrganizationFixture {
  /** 同级保护同时限制可授查询和实际授予。 */
  @Test
  @DisplayName("TC-R11 同级保护同时限制可授查询和实际授予")
  void R11_peerProtection() {
    base.setManagementLevel(3);
    target.assignRole(base);
    assertCode("MANAGEMENT_SCOPE_DENIED",
        () -> personnel.assignableRoles(HEADER, 2L, new AssignableRoleQuery()));
    ReplaceUserRolesCommand change = new ReplaceUserRolesCommand();
    change.setIds(List.of());
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> personnel.replaceRoles(HEADER, 2L, change));
    assertTrue(target.getRoles().contains(base));
  }
}
