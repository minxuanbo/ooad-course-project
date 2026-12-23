package com.municipal.rbaccore.r23;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对自定义角色的级别与编码。 */
class R23FunctionalCustomRoleTest extends FunctionalOrganizationFixture {
  /** 取消固定级别后角色可自定义且更名保留编码。 */
  @Test
  @DisplayName("TC-R23 取消固定级别后角色可自定义且更名保留编码")
  void R23_customRole() {
    base.setManagementLevel(null);
    assertTrue(base.isCustom());
    base.rename("  业务观察员  ");
    assertEquals("业务观察员", base.getName());
    assertEquals("base", base.getCode());
    base.replacePermissions(List.of());
    assertTrue(base.getPermissions().isEmpty());
  }
}
