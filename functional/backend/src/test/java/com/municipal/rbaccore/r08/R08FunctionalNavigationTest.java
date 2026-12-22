package com.municipal.rbaccore.r08;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对菜单可见性与实际读取权限的关系。 */
class R08FunctionalNavigationTest {
  /** 只授详情不显示菜单且失去人员读取映射后入口消失。 */
  @Test
  @DisplayName("TC-R08 只授详情不显示菜单且失去人员读取映射后入口消失")
  void R08_navigation() {
    assertNull(RbacCatalog.navigationMenuForRead("rbac.logs.detail.read", route -> true, true));
    assertEquals("rbac.workspace",
        RbacCatalog.navigationMenuForRead("rbac.users.read", route -> true, false));
    assertNull(RbacCatalog.navigationMenuForRead("rbac.users.read", route -> false, true));
  }
}
