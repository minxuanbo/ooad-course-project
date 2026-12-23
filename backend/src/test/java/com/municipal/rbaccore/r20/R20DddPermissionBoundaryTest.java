package com.municipal.rbaccore.r20;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.ApiResource;
import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.service.ddd.domain.model.policy.AuthorizationPolicy;
import com.municipal.rbaccore.shared.DddPermissionBoundaryFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证权限所属应用、可导出条件和映射约束。 */
class R20DddPermissionBoundaryTest extends DddPermissionBoundaryFixture {
  /** 跨系统旧关联保留给管理端核对，但不能为当前应用提供路由。 */
  @Test
  @DisplayName("TC-R20 混合历史映射只贡献本应用启用路由，外部短码拒绝整组导出")
  void R20_separatesForeignMappingsFromActiveRoutes() {
    Permission mixed =
        Permission.restore(
            11L, rbac, null, "mixed", "旧映射", Permission.Type.API, true, Set.of(read, foreign));
    Permission legacyOnly =
        Permission.restore(
            12L, rbac, null, "old", "仅旧映射", Permission.Type.API, true, Set.of(foreign));
    assertThat(mixed.hasConfiguredApis()).isTrue();
    assertThat(legacyOnly.hasConfiguredApis()).isTrue();
    assertThat(permission(rbac, Set.of()).hasConfiguredApis()).isFalse();
    assertThat(mixed.configuredApis()).containsExactlyInAnyOrder(read, foreign);
    assertThat(mixed.exportable()).isFalse();
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () ->
                        new Permission(
                            13L,
                            rbac,
                            null,
                            "bad",
                            "错误归属",
                            Permission.Type.API,
                            true,
                            Set.of(),
                            Set.of(read)))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_MAPPING);
    assertThat(
            assertThrows(DomainRuleViolation.class, () -> permission(rbac, Set.of(foreign))).rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_MAPPING);
    ApiResource disabledSource = new ApiResource(3L, disabled, read.route(), true);
    Permission inactive = permission(rbac, Set.of(disabledSource));
    assertThat(inactive.exportable()).isFalse();
    AuthorizationFacts current = facts(Set.of(mixed, legacyOnly, inactive));
    assertThat(AuthorizationPolicy.effectivePermissions(current)).containsExactly(mixed);
    assertThat(AuthorizationPolicy.routes(current)).containsExactly(read.route());
  }

  /** 计划授权与对外导出对停用、未接入应用有不同要求。 */
  @Test
  @DisplayName("TC-R20 未登记和停用管理端不可选，未接入或停用的权限不可导出")
  void R20_distinguishesSelectionFromExport() {
    Permission offline = permission(disabled, Set.of(read));
    Permission preparing = permission(pending, Set.of(read));
    Permission available = permission(rbac, Set.of(read));
    assertThat(offline.selectableIn(Set.of("rbac"))).isFalse();
    assertThat(available.selectableIn(Set.of())).isFalse();
    assertThat(available.selectableIn(Set.of("rbac"))).isTrue();
    assertThat(preparing.exportable()).isFalse();
    assertThat(offline.exportable()).isFalse();
    assertThat(available.exportable()).isTrue();
    assertThat(available.changeAvailability(null)).isEqualTo(available);
    assertThat(available.changeAvailability(false).exportable()).isFalse();
  }
}
