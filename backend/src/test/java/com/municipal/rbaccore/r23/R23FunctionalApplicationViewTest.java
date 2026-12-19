package com.municipal.rbaccore.r23;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.service.functional.identity.FunctionalApplicationViewReader;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 外部身份只导出所属应用中全部映射有效的短码。 */
class R23FunctionalApplicationViewTest extends PermissionProjectionBoundaryFixture {
  /** 准入入口要校验权限所属应用和 API 侧的独立应用事实。 */
  @Test
  @DisplayName("TC-R23 外部投影排除异应用与停用映射，未完成接入时拒绝业务授权")
  void R23_rejectsInvalidApplicationMappingsBeforeProjection() {
    FunctionalApplicationViewReader reader =
        new FunctionalApplicationViewReader(users, permissions, functional, operations);
    PermissionEntity view = new PermissionEntity(other, "view", "外部查看", PermissionType.API);
    setField(view, "id", 7L);
    role.grantPermission(view);
    when(permissions.directPermissions(4L, Set.of(6L, 7L), Set.of("other")))
        .thenReturn(List.of(view));
    setField(view, "apis", Set.of(new ApiResourceEntity(rbac, "GET", USERS)));
    assertDenied(reader);
    ApplicationSystemEntity apiOwner = new ApplicationSystemEntity("other", "外部");
    setField(apiOwner, "id", 2L);
    ApiResourceEntity route = new ApiResourceEntity(apiOwner, "GET", USERS);
    setField(view, "apis", Set.of(route));
    apiOwner.setEnabled(false);
    assertDenied(reader);
    apiOwner.setEnabled(true);
    route.setEnabled(false);
    assertDenied(reader);
    route.setEnabled(true);
    other.setEnabled(false);
    assertDenied(reader);
    other.setEnabled(true);
    other.setConnectionStatus(ConnectionStatus.PENDING);
    assertDenied(reader);
    other.setConnectionStatus(ConnectionStatus.CONNECTED);
    ApplicationIdentityResult identity =
        reader.view(4L, "other", null, reader.requireAccess(4L, "other"));
    assertThat(identity.permissions()).containsExactly("view");
    assertThat(identity.allowsRoute("GET", USERS)).isTrue();
  }

  /** 任一映射失效都会使唯一短码失效，不能继续生成身份投影。 */
  private void assertDenied(FunctionalApplicationViewReader reader) {
    assertThat(
            assertThrows(BusinessException.class, () -> reader.requireAccess(4L, "other"))
                .getCode())
        .isEqualTo("APPLICATION_ACCESS_DENIED");
  }
}
