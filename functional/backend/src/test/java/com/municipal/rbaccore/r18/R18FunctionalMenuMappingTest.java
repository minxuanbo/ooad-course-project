package com.municipal.rbaccore.r18;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.MenuMapping;
import com.municipal.rbaccore.service.functional.core.MenuMapping.Api;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证仅折叠父菜单已完整包含的基础读取，保留独立写入和额外接口。 */
class R18FunctionalMenuMappingTest {

  /** 仅折叠父菜单已完整包含的基础读取，保留独立写入和额外接口。 */
  @Test
  @DisplayName("TC-R18 仅折叠父菜单已完整包含的基础读取，保留独立写入和额外接口")
  void R18_MenuMapping() {
    assertThat(MenuMapping.candidate(PermissionType.MENU, true, "rbac.workspace",
        PermissionType.BUTTON, "rbac.users.read")).isTrue();
    assertThat(MenuMapping.candidate(PermissionType.MENU, true, "rbac.workspace",
        PermissionType.BUTTON, "rbac.users.disable")).isFalse();
    Set<Long> menu = Set.of(1L);
    assertThat(MenuMapping.covers(menu, List.of())).isFalse();
    assertThat(MenuMapping.covers(menu, List.of(new Api(1L, "GET")))).isTrue();
    assertThat(MenuMapping.covers(menu, List.of(new Api(1L, "POST")))).isFalse();
    assertThat(MenuMapping.covers(menu, List.of(new Api(1L, "GET"), new Api(2L, "GET")))).isFalse();
  }
}
