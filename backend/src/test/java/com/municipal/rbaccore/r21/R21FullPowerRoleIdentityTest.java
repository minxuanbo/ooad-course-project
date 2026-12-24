package com.municipal.rbaccore.r21;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.shared.FullPowerDelegationFixture;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证新建与已保存角色的身份以及角色选权的完整性。 */
class R21FullPowerRoleIdentityTest extends FullPowerDelegationFixture {
  /** 新实例彼此独立，已保存角色的身份不随可变属性变化。 */
  @Test
  @DisplayName("TC-R21 显式停用的新角色与已有角色按各自身份保留")
  void R21_usesPersistentIdentityOnlyAfterCreation() {
    Role draft = Role.custom(" TEST ", " 草稿 ", false);
    Role other = Role.custom("TEST", "草稿", null);
    assertThat(draft.enabled()).isFalse();
    assertThat(other.enabled()).isTrue();
    assertThat(draft.equals(draft)).isTrue();
    assertThat(draft.equals(other)).isFalse();
    assertThat(draft.equals(5L)).isFalse();
    assertThat(new HashSet<>(List.of(draft, other))).hasSize(2);
    assertThat(base.equals(new Role(5L, "BASE", "旧名", 5, false, Set.of()))).isTrue();
    assertThat(base.equals(draft)).isFalse();
  }

  /** 以对象身份保留两份同号冲突事实，验证聚合拒绝不一致的目录快照。 */
  @Test
  @DisplayName("TC-R21 未登记的候选权限、错号或重复权限快照均不得覆盖角色权限")
  void R21_preservesExistingGrantsOnConflict() {
    ApplicationSystem system = new ApplicationSystem(1L, "rbac", "权限", true);
    Permission original =
        new Permission(1L, system, null, "read", "读取", Permission.Type.BUTTON, true, Set.of());
    Permission conflicting =
        new Permission(1L, system, null, "read", "旧名称", Permission.Type.BUTTON, true, Set.of());
    Role role = new Role(2L, "READ", "读者", null, true, Set.of(original));
    Permission.Selection request = new Permission.Selection(List.of(1L));
    Set<Permission> duplicates = Collections.newSetFromMap(new IdentityHashMap<>());
    duplicates.add(original);
    duplicates.add(conflicting);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> role.replacePermissions(Set.of(original), request, Set.of()))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_PERMISSION);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () ->
                        role.replacePermissions(
                            Set.of(original),
                            new Permission.Selection(List.of(2L)),
                            Set.of("rbac")))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_PERMISSION);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> role.replacePermissions(duplicates, request, Set.of("rbac")))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.INVALID_PERMISSION);
    assertThat(role.permissions()).singleElement().isSameAs(original);
  }

  /** 空选集可直接清空角色，无需用候选应用目录复核原权限。 */
  @Test
  @DisplayName("TC-R21 候选目录不含原授权应用时仍可清空直接权限")
  void R21_clearsDirectGrantsWithoutCheckingTheirApplications() {
    ApplicationSystem system = new ApplicationSystem(1L, "rbac", "权限", true);
    Permission original =
        new Permission(1L, system, null, "read", "读取", Permission.Type.BUTTON, true, Set.of());
    Role role = new Role(2L, "READ", "读者", null, true, Set.of(original));
    Role changed = role.replacePermissions(Set.of(), new Permission.Selection(List.of()), Set.of());
    assertThat(changed).isSameAs(role);
    assertThat(role.permissions()).isEmpty();
  }
}
