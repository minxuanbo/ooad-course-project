package com.municipal.rbaccore.r02;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.PermissionProjectionBoundaryFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 管理准入只认可当前启用的应用路由。 */
class R02FunctionalApplicationRouteTest extends PermissionProjectionBoundaryFixture {
  /** 其他链路均有效时，验证应用启停对登录权限的影响。 */
  @Test
  @DisplayName("TC-R02 管理应用停用时不能提供登录路由")
  void R02_requiresEnabledApplication() {
    ApiResourceJpaRepository.RouteFacts row = mock(ApiResourceJpaRepository.RouteFacts.class);
    when(row.getRouteMethod()).thenReturn(RbacCatalog.LOGIN_ROUTE.method());
    when(row.getRoutePath()).thenReturn(RbacCatalog.LOGIN_ROUTE.path());
    when(row.getPermissionSystemId()).thenReturn(1L);
    when(row.getRouteSystemId()).thenReturn(1L);
    when(row.getSubjectEnabled()).thenReturn(true);
    when(row.getPermissionEnabled()).thenReturn(true);
    when(row.getRouteEnabled()).thenReturn(true);
    when(apis.routeFacts(4L, Set.of(6L), "rbac")).thenReturn(List.of(row));
    assertThat(functional.canEnter(4L)).isFalse();
    when(row.getApplicationEnabled()).thenReturn(true);
    assertThat(functional.canEnter(4L)).isTrue();
  }
}
