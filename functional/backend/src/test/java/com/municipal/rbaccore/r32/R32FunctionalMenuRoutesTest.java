package com.municipal.rbaccore.r32;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对现行人员菜单和旧版回执的读取范围。 */
class R32FunctionalMenuRoutesTest {
  private static final String USERS = "/api/users";
  private static final String DEPARTMENTS = "/api/departments/tree";

  /** 现行人员菜单同时允许两项读取，不包含写操作。 */
  @Test
  @DisplayName("TC-R32 人员管理菜单只授予人员列表和部门树读取")
  void R32_personnelMenuReads() {
    assertEquals(
        List.of(new RbacCatalog.Route("GET", USERS),
            new RbacCatalog.Route("GET", DEPARTMENTS)),
        RbacCatalog.menuRoutes().get("rbac.workspace"));
  }

  /** 旧回执只按原菜单重算并且不可篡改。 */
  @Test
  @DisplayName("TC-R32 旧回执只按原菜单重算并且不可篡改")
  void R32_menuRoutes() {
    Map<String, List<RbacCatalog.Route>> routes = RbacCatalog.receiptMenuRoutes();
    assertEquals(7, routes.size());
    assertEquals(List.of(new RbacCatalog.Route("GET", USERS)), routes.get("rbac.workspace"));
    assertEquals(2, routes.get("rbac.resources.menu").size());
    assertThrows(UnsupportedOperationException.class, routes::clear);
  }
}
