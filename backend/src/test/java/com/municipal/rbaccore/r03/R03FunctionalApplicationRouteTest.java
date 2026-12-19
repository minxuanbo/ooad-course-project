package com.municipal.rbaccore.r03;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 管理准入只认可当前已接入且启用的应用路由。 */
class R03FunctionalApplicationRouteTest extends PermissionProjectionBoundaryFixture {
  /** 其他链路均可用时，启用和完成接入仍是管理准入的必要条件。 */
  @Test
  @DisplayName("TC-R03 管理应用未启用或尚未接入时不能提供登录路由")
  void R03_requiresEnabledConnectedApplication() {
    ApiResourceJpaRepository.RouteFacts row = mock(ApiResourceJpaRepository.RouteFacts.class);
    when(row.getRouteMethod()).thenReturn(RbacCatalog.LOGIN_ROUTE.method());
    when(row.getRoutePath()).thenReturn(RbacCatalog.LOGIN_ROUTE.path());
    when(row.getPermissionSystemId()).thenReturn(1L);
    when(row.getRouteSystemId()).thenReturn(1L);
    when(row.getSubjectEnabled()).thenReturn(true);
    when(row.getPermissionEnabled()).thenReturn(true);
    when(row.getRouteEnabled()).thenReturn(true);
    when(row.getApplicationStatus()).thenReturn(ConnectionStatus.PENDING);
    when(apis.routeFacts(4L, Set.of(6L), "rbac")).thenReturn(List.of(row));
    assertThat(functional.canEnter(4L)).isFalse();
    when(row.getApplicationEnabled()).thenReturn(true);
    assertThat(functional.canEnter(4L)).isFalse();
    when(row.getApplicationStatus()).thenReturn(ConnectionStatus.CONNECTED);
    assertThat(functional.canEnter(4L)).isTrue();
  }
}
