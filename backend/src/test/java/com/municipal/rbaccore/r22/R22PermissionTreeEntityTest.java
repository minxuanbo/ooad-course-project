package com.municipal.rbaccore.r22;

import static com.municipal.rbaccore.service.port.resource.PermissionType.*;
import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 核对权限树的局部不变量和同应用映射。 */
class R22PermissionTreeEntityTest {
  private final ApplicationSystemEntity system = new ApplicationSystemEntity("sample", "样例系统");

  /** 构造本测试系统中的权限夹具，不生成额外授权。 */
  private PermissionEntity permission(String code, PermissionType type) {

    return new PermissionEntity(system, code, code, type);
  }

  /** 权限自指、循环和跨系统父级拒绝后，原关联不得丢失。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R22 权限自指、循环和跨系统父级拒绝后，原关联不得丢失。")
  void R22_PermissionTreesRejectSelfCyclesAndCrossSystemParentsWithoutUnlinking() {
    PermissionEntity root = permission("root", MENU);
    PermissionEntity child = permission("child", MENU);
    PermissionEntity leaf = permission("leaf", MENU);
    child.moveTo(root);
    leaf.moveTo(child);
    assertThrows(IllegalArgumentException.class, () -> child.moveTo(child));
    assertThrows(IllegalArgumentException.class, () -> root.moveTo(leaf));
    PermissionEntity other =
        new PermissionEntity(new ApplicationSystemEntity("other", "其他"), "other", "其他", MENU);
    assertThrows(IllegalArgumentException.class, () -> child.moveTo(other));
    assertSame(root, child.getParent());
    assertEquals(List.of(child), root.getChildren().stream().toList());
    assertNull(other.getParent());
    assertTrue(other.getChildren().isEmpty());
  }

  /** 按钮不能挂子节点，移动子节点后类型检查使用最新集合。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R22 按钮不能挂子节点，移动子节点后类型检查使用最新集合。")
  void R22_ButtonCannotBeParentAndMovingChildrenKeepsTypeChecksCurrent() {
    PermissionEntity oldParent = permission("old", MENU);
    PermissionEntity newParent = permission("new", MENU);
    PermissionEntity button = permission("button", BUTTON);
    button.moveTo(oldParent);
    assertThrows(IllegalArgumentException.class, () -> oldParent.changeType(BUTTON));
    assertThrows(IllegalArgumentException.class, () -> newParent.moveTo(button));
    assertNull(newParent.getParent());
    button.moveTo(newParent);
    oldParent.changeType(BUTTON);
    assertEquals(BUTTON, oldParent.getType());
    assertTrue(oldParent.getChildren().isEmpty());
    assertThrows(IllegalArgumentException.class, () -> newParent.changeType(BUTTON));
    button.moveTo(null);
    newParent.changeType(BUTTON);
    newParent.changeType(MENU);
    oldParent.moveTo(newParent);
    assertSame(newParent, oldParent.getParent());
  }

  /** API映射先检查同系统再变更，拒绝时不留部分关联。 */
  @Test
  @org.junit.jupiter.api.DisplayName("TC-R22 API映射先检查同系统再变更，拒绝时不留部分关联。")
  void R22_ApiMappingsRequireSameSystemAndRejectBeforeMutating() {
    PermissionEntity permission = permission("read", BUTTON);
    ApiResourceEntity api = new ApiResourceEntity(system, " get ", "/__t02__/sample");
    ApiResourceEntity other =
        new ApiResourceEntity(
            new ApplicationSystemEntity("sample", "同名但未持久化的另一系统"), "GET", "/__t02__/other");
    permission.mapApi(api);
    permission.mapApi(api);
    assertThrows(IllegalArgumentException.class, () -> permission.mapApi(other));
    assertEquals(1, permission.getApis().size());
    assertEquals("GET", api.getHttpMethod());
    permission.unmapApi(api);
    assertTrue(permission.getApis().isEmpty());
  }
}
