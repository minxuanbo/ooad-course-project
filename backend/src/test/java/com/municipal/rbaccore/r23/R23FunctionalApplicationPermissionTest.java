package com.municipal.rbaccore.r23;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ApplicationPermissions;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Contribution;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Grant;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Mapping;
import com.municipal.rbaccore.service.functional.core.ApplicationPermissions.Permission;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog.Operation;
import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 检查真实外部 API 门禁使用的纯投影和路由判定。 */
class R23FunctionalApplicationPermissionTest {

  /** 不完整映射不可导出，门禁只接受该应用下的来源和精确方法路径。 */
  @Test
  @DisplayName("TC-R23 函数式外部门禁只使用可见权限与本应用贡献者")
  void R23_ExternalDecisionUsesOnlyValidProjectedRoutes() {
    Route route = new Route("POST", "/terms");
    List<Permission> visible = ApplicationPermissions.visible(List.of(
        new Permission(1L, "LOGIN", true, false, List.of()),
        new Permission(2L, "TC", true, true, List.of(new Mapping(route, true))),
        new Permission(3L, "INVALID", true, true, List.of(new Mapping(route, false))),
        new Permission(4L, "UNMAPPED", true, true, List.of()),
        new Permission(5L, "STOPPED", false, false, List.of())));
    assertThat(ApplicationPermissions.admits(visible, Optional.of("LOGIN"))).isTrue();
    assertThat(ApplicationPermissions.admits(visible, Optional.of("INVALID"))).isFalse();
    assertThat(ApplicationPermissions.admits(List.of(), Optional.empty())).isFalse();

    ApplicationIdentityResult identity = ApplicationPermissions.project(8L, "course", visible, List.of(
        new Grant("employee", List.of(new Contribution("teacher", Set.of(1L, 2L)),
            new Contribution("other", Set.of(3L))))));
    assertThat(identity.roles()).containsExactly("employee");
    assertThat(identity.permissions()).containsExactly("LOGIN", "TC");
    assertThat(identity.operationRoleCodes()).containsExactlyInAnyOrder("employee", "teacher");
    assertThat(ApplicationPermissions.allowsOperation(identity,
        new Operation("POST", "/terms", true, Set.of("teacher")))).isTrue();
    assertThat(ApplicationPermissions.allowsOperation(identity,
        new Operation("GET", "/terms", true, Set.of("teacher")))).isFalse();
    assertThat(ApplicationPermissions.allowsOperation(identity,
        new Operation("GET", "/terms", true, Set.of("other")))).isTrue();
  }
}
