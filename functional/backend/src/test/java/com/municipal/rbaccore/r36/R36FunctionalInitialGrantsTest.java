package com.municipal.rbaccore.r36;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.InitialGrants;
import com.municipal.rbaccore.service.port.bootstrap.InitialRole;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证首次授权按角色选择权限并去重补齐所属菜单，普通员工不获管理权。 */
class R36FunctionalInitialGrantsTest {

  /** 首次授权按角色选择权限并去重补齐所属菜单，普通员工不获管理权。 */
  @Test
  @DisplayName("TC-R36 首次授权按角色选择权限并去重补齐所属菜单，普通员工不获管理权")
  void R36_InitialGrants() {
    Set<String> menus = Set.of("rbac.workspace", "rbac.logs.menu");
    Set<String> permissions = Set.of(RbacCatalog.LOGIN_CODE, "rbac.users.read", "rbac.logs.read");
    assertThat(InitialGrants.codes(InitialRole.EMPLOYEE, menus, permissions)).isEmpty();
    assertThat(InitialGrants.codes(InitialRole.PROJECT_MANAGER, menus, permissions))
        .containsExactlyInAnyOrder("rbac.workspace", RbacCatalog.LOGIN_CODE, "rbac.users.read");
    assertThat(InitialGrants.codes(InitialRole.PROJECT_MANAGER, Set.of(), Set.of("rbac.users.read")))
        .containsExactly("rbac.users.read");
    assertThat(InitialGrants.codes(InitialRole.SYSTEM_ADMIN, menus, permissions))
        .containsExactlyInAnyOrder("rbac.workspace", "rbac.logs.menu", RbacCatalog.LOGIN_CODE,
            "rbac.users.read", "rbac.logs.read");
  }
}
