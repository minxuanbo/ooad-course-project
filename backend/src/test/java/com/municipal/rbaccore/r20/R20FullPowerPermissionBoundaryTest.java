package com.municipal.rbaccore.r20;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.fullpower.domain.model.ApiResource;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.PermissionTree;
import com.municipal.rbaccore.shared.FullPowerPermissionBoundaryFixture;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证权限所属应用、可导出条件和映射约束。 */
class R20FullPowerPermissionBoundaryTest extends FullPowerPermissionBoundaryFixture {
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
    assertThat(legacyOnly.managementRoutes()).isEmpty();
    assertThat(mixed.managementRoutes()).containsExactly(read.route());
    assertThat(inactive.managementRoutes()).isEmpty();
    ApiResource pendingSource = new ApiResource(4L, pending, read.route(), true);
    assertThat(permission(rbac, Set.of(pendingSource)).managementRoutes()).isEmpty();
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
    assertThat(offline.managementRoutes()).isEmpty();
    assertThat(preparing.managementRoutes()).isEmpty();
    assertThat(available.activeIn(Set.of())).isFalse();
    assertThat(preparing.activeIn(Set.of("rbac"))).isFalse();
    assertThat(offline.activeIn(Set.of("rbac"))).isFalse();
    assertThat(available.activeIn(Set.of("rbac"))).isTrue();
    assertThat(available.changeAvailability(false).exportable()).isFalse();
  }

  /** 相同编号的冲突事实和数量相同但编号不符的结果都不能写回。 */
  @Test
  @DisplayName("TC-R20 映射解析冲突保留原 API，空状态变更保持原实例")
  void R20_keepsMappingsWhenResolvedKeysConflict() {
    Permission original = permission(rbac, Set.of(read));
    assertThat(read.changeAvailability(null)).isSameAs(read);
    Set<ApiResource> conflicting = Set.of(read, read.changeAvailability(false));
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> original.replaceApis(conflicting, List.of(new ApiResource.Key(1L))))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_MAPPING);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> original.replaceApis(Set.of(read), List.of(new ApiResource.Key(2L))))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_MAPPING);
    assertThat(original.apis()).containsExactly(read);
  }

  /** 祖先已经成环时，即使不经过当前节点也不能接入该路径。 */
  @Test
  @DisplayName("TC-R20 跨应用父菜单或已有祖先环均不能改变权限节点")
  void R20_rejectsInvalidAncestorsAtomically() {
    Permission original = permission(rbac, Set.of(read));
    Permission outside =
        new Permission(1L, external, null, "out", "外部", Permission.Type.MENU, true, Set.of());
    Permission first = new Permission(2L, rbac, 3L, "a", "甲", Permission.Type.MENU, true, Set.of());
    Permission second =
        new Permission(3L, rbac, 2L, "b", "乙", Permission.Type.MENU, true, Set.of());
    PermissionTree tree = new PermissionTree(Map.of(1L, outside, 2L, first, 3L, second));
    for (Long parent : List.of(1L, 2L)) {
      assertThat(
              assertThrows(
                      DomainRuleViolation.class,
                      () -> original.reviseNode(tree, parent, Permission.Type.BUTTON, false))
                  .rule())
          .isEqualTo(DomainRuleViolation.Rule.INVALID_TREE);
      assertThat(original.parentId()).isNull();
      assertThat(original.type()).isEqualTo(Permission.Type.API);
      assertThat(original.enabled()).isTrue();
    }
  }

  /** 已有身份仅比较编号，未落库的同名新对象独立存在。 */
  @Test
  @DisplayName("TC-R20 权限身份不随映射或启停变化，新权限互不覆盖")
  void R20_distinguishesTransientFromStoredIdentity() {
    Permission draft =
        new Permission(null, rbac, null, "draft", "新权限", Permission.Type.BUTTON, true, Set.of());
    Permission other =
        new Permission(null, rbac, null, "draft", "新权限", Permission.Type.BUTTON, true, Set.of());
    assertThat(draft.equals(draft)).isTrue();
    assertThat(draft.equals(other)).isFalse();
    assertThat(draft.equals(read)).isFalse();
    assertThat(new HashSet<>(List.of(draft, other))).hasSize(2);
    Permission stored = permission(rbac, Set.of(read));
    assertThat(stored.equals(permission(rbac, Set.of()))).isTrue();
    assertThat(stored.equals(draft)).isFalse();
  }
}
