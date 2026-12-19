package com.municipal.rbaccore.r33;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证结构化和函数式权限投影的导航与已授关系。 */
class R33PermissionProjectionBoundaryTest extends PermissionProjectionBoundaryFixture {
  /** 映射模拟历史库同时保留的异应用、异方法、异路径记录。 */
  @Test
  @DisplayName("TC-R33 未登记应用不展示，历史错配不能获得人员菜单")
  void R33_requiresSameSystemMethodAndTemplate() {
    PermissionEntity unknown = new PermissionEntity(other, "view", "外部查看", PermissionType.BUTTON);
    setField(unknown, "id", 7L);
    role.grantPermission(unknown);
    ApiResourceEntity foreign = new ApiResourceEntity(other, "GET", USERS);
    ApiResourceEntity write = new ApiResourceEntity(rbac, "POST", USERS);
    ApiResourceEntity unrelated = new ApiResourceEntity(rbac, "GET", ROLES);
    setField(read, "apis", Set.of(foreign, write, unrelated));
    assertOverview(null);
    setField(read, "apis", Set.of(new ApiResourceEntity(rbac, "GET", USERS)));
    assertOverview("rbac.workspace");
  }

  /** 有效权限集合及应用摘要须一起排除未登记系统。 */
  private void assertOverview(String menu) {
    for (EffectivePermissionsResult result :
        List.of(
            functional.permissionOverview(user, true), structured.permissionOverview(user, true))) {
      assertThat(result.applications())
          .singleElement()
          .satisfies(system -> assertThat(system.getCode()).isEqualTo("rbac"));
      assertThat(result.permissions())
          .singleElement()
          .satisfies(
              item -> {
                assertThat(item.getCode()).isEqualTo("rbac.users.read");
                assertThat(item.getNavigationMenu()).isEqualTo(menu);
                assertThat(item.getSources())
                    .singleElement()
                    .satisfies(source -> assertThat(source.getAssignedRoleId()).isEqualTo(5L));
              });
    }
  }

  /** 停用人员仍可在管理界面查到已授关系，但其有效来源立即消失。 */
  @Test
  @DisplayName("TC-R33 停用人员的角色仍有记录，有效权限与授权来源清空")
  void R33_preservesDisabledAccountHistoryOnly() {
    when(permissions.effectivePermissions(4L, Set.of(6L), "rbac")).thenReturn(List.of(read));
    assertThat(structured.permissions(4L)).containsExactly(read);
    user.setEnabled(false);
    assertThat(structured.permissions(4L)).isEmpty();
    assertThat(structured.activeRoleSources(user)).isEmpty();
    assertThat(functional.activeRoleSources(user)).isEmpty();
    for (EffectivePermissionsResult result :
        List.of(
            functional.permissionOverview(user, true), structured.permissionOverview(user, true))) {
      assertThat(result.permissions()).isEmpty();
      assertThat(result.roles())
          .singleElement()
          .satisfies(item -> assertThat(item.getRoleId()).isEqualTo(5L));
    }
  }
}
