package com.municipal.rbaccore.r18;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.PermissionTree;
import com.municipal.rbaccore.service.functional.core.PermissionTree.Parent;
import com.municipal.rbaccore.service.functional.core.PermissionTree.Problem;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证父级必须同应用且为菜单，不能让有子项的权限变成按钮或形成环。 */
class R18FunctionalPermissionTreeTest {

  /** 父级必须同应用且为菜单，不能让有子项的权限变成按钮或形成环。 */
  @Test
  @DisplayName("TC-R18 父级必须同应用且为菜单，不能让有子项的权限变成按钮或形成环")
  void R18_PermissionTree() {
    Parent other = new Parent(2L, PermissionType.BUTTON);
    Parent button = new Parent(1L, PermissionType.BUTTON);
    Parent menu = new Parent(1L, PermissionType.MENU);
    assertThat(PermissionTree.needsChildren(1L, null, menu)).isFalse();
    assertThat(PermissionTree.needsChildren(1L, PermissionType.MENU, null)).isFalse();
    assertThat(PermissionTree.needsChildren(1L, PermissionType.BUTTON, other)).isFalse();
    assertThat(PermissionTree.needsChildren(1L, PermissionType.BUTTON, null)).isTrue();
    assertThat(PermissionTree.needsChildren(1L, PermissionType.BUTTON, menu)).isTrue();
    assertThat(PermissionTree.validate(1L, PermissionType.BUTTON, true, other)).contains(Problem.SYSTEM);
    assertThat(PermissionTree.validate(1L, PermissionType.BUTTON, true, menu)).contains(Problem.TYPE);
    assertThat(PermissionTree.validate(1L, null, false, button)).contains(Problem.TYPE);
    assertThat(PermissionTree.validate(1L, PermissionType.MENU, true, menu)).isEmpty();
    assertThat(PermissionTree.validate(1L, PermissionType.BUTTON, false, null)).isEmpty();
    assertThat(PermissionTree.canVisit(1L, Set.of(2L), 3L)).isTrue();
    assertThat(PermissionTree.canVisit(1L, Set.of(2L), 1L)).isFalse();
    assertThat(PermissionTree.canVisit(1L, Set.of(2L), 2L)).isFalse();
  }
}
