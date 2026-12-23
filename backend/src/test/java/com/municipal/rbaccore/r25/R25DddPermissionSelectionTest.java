package com.municipal.rbaccore.r25;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.shared.DddDelegationFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 角色选权时核对同编号权限的一致性。 */
class R25DddPermissionSelectionTest extends DddDelegationFixture {
  /** 只依赖编号解析时不能让多份不一致的记录被静默去重。 */
  @Test
  @DisplayName("TC-R25 角色选权拒绝相同编号的冲突快照")
  void R25_rejectsRepeatedPermissionIdentity() {
    ApplicationSystem system = new ApplicationSystem(1L, "rbac", "权限", true);
    Permission read =
        new Permission(3L, system, null, "read", "读取", Permission.Type.BUTTON, true, Set.of());
    Permission old =
        new Permission(3L, system, null, "read", "旧名称", Permission.Type.BUTTON, true, Set.of());
    Set<Permission> duplicates = Set.of(read, old);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () ->
                        manager.replacePermissions(
                            duplicates, new Permission.Selection(List.of(3L)), Set.of("rbac")))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_PERMISSION);
    assertThat(manager.permissions()).isEmpty();
  }
}
