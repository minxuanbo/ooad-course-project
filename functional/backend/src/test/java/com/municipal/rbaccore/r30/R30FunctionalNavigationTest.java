package com.municipal.rbaccore.r30;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的只授详情不显示菜单且失去人员读取映射后入口消失。 */
class R30FunctionalNavigationTest {
  /** 只授详情不显示菜单且失去人员读取映射后入口消失。 */
  @Test
  @DisplayName("TC-R30 只授详情不显示菜单且失去人员读取映射后入口消失")
  void R30_navigation() {
    assertNull(RbacCatalog.navigationMenuForRead("rbac.logs.detail.read", route -> true, true));
    assertEquals("rbac.workspace",
        RbacCatalog.navigationMenuForRead("rbac.users.read", route -> true, false));
    assertNull(RbacCatalog.navigationMenuForRead("rbac.users.read", route -> false, true));
  }
}
