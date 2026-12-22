package com.municipal.rbaccore.r32;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的旧回执只按原菜单重算并且不可篡改。 */
class R32FunctionalMenuRoutesTest {
  /** 旧回执只按原菜单重算并且不可篡改。 */
  @Test
  @DisplayName("TC-R32 旧回执只按原菜单重算并且不可篡改")
  void R32_menuRoutes() {
    Map<String, List<RbacCatalog.Route>> routes = RbacCatalog.receiptMenuRoutes();
    assertEquals(7, routes.size());
    assertEquals(List.of(new RbacCatalog.Route("GET", "/api/users")), routes.get("rbac.workspace"));
    assertEquals(2, routes.get("rbac.resources.menu").size());
    assertThrows(UnsupportedOperationException.class, routes::clear);
  }
}
