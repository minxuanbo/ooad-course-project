package com.municipal.rbaccore.r36;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 首次目录必须允许同一页面的各操作独立授予，仅批量导入的三个步骤共享一个按钮。 */
class R36CatalogGranularityTest {
  private static final String CONSTRAINTS = "/api/role-constraints";
  private static final String IMPORT_TEMPLATE = "/api/users/import/template";
  private static final String IMPORT_PREVIEW = "/api/users/import/preview";
  private static final String IMPORT_CONFIRM = "/api/users/import/confirm";
  private static final String USER_LIST = "/api/users";
  private static final String PROFILE = "/api/users/{id}/profile";

  /** 新增菜单时，发布计划与回执复算必须都能找到对应的读取接口。 */
  @Test
  @DisplayName("TC-R36 全部菜单都有回执映射，授权约束菜单只读取规则列表")
  void R36_AllMenusParticipateInReceipt() {
    assertEquals(RbacCatalog.menus().keySet(), RbacCatalog.receiptMenuRoutes().keySet());
    assertEquals(RbacCatalog.menus().keySet(), RbacCatalog.menuRoutes().keySet());
    assertEquals(
        List.of(new RbacCatalog.Route("GET", CONSTRAINTS)),
        RbacCatalog.menuRoutes().get("rbac.roles.constraints.menu"));
  }

  /** 批量导入按一次操作授权，其余按钮分别独立映射，维护恢复集合保持不变。 */
  @Test
  @DisplayName("TC-R36 操作与登录独立授权，47 个资源不遗漏不重叠且完整 K 仍为 17")
  void R36_SeparatesEveryManagementOperation() {
    Set<RbacCatalog.Route> unique = new HashSet<>();
    RbacCatalog.definitions()
        .forEach(
            (code, routes) -> {
              assertEquals("rbac.users.import".equals(code) ? 3 : 1, routes.size(), code + "不能默认捆绑其他按钮接口");
              routes.forEach(route -> assertTrue(unique.add(route), code + "与其他默认权限重复映射"));
            });
    assertEquals(47, unique.size());
    assertEquals(
        List.of(new RbacCatalog.Route("GET", IMPORT_TEMPLATE),
            new RbacCatalog.Route("POST", IMPORT_PREVIEW),
            new RbacCatalog.Route("POST", IMPORT_CONFIRM)),
        RbacCatalog.definitions().get("rbac.users.import"));
    assertEquals(17, RbacCatalog.maintenanceRoutes().size());
    RbacCatalog.Route edit = new RbacCatalog.Route("PUT", PROFILE);
    assertEquals(Set.of(edit), Set.copyOf(RbacCatalog.definitions().get("rbac.users.profile.write")));
    assertFalse(RbacCatalog.maintenanceRoutes().contains(edit));
    assertFalse(RbacCatalog.PERSONNEL.contains("rbac.users.profile.write"));
    assertEquals(
        Set.of(new RbacCatalog.Route("GET", USER_LIST)),
        Set.copyOf(RbacCatalog.definitions().get("rbac.users.read")));
  }
}
