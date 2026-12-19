package com.municipal.rbaccore.r41;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.RoleHierarchy;
import com.municipal.rbaccore.shared.DddDelegationFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** DDD 角色图核对父关系写入、权限子集与候选排除。 */
class R41DddHierarchyPropagationTest extends DddDelegationFixture {
  /** 目录中不一致的父角色不得写入继承图。 */
  @Test
  @DisplayName("TC-R41 同号重复定义及父角色编号错配均拒绝整组替换")
  void R41_rejectsRepeatedOrMismatchedParents() {
    Role child = new Role(7L, "CHILD", "子角色", null, true, Set.of());
    RoleHierarchy graph = RoleHierarchy.empty();
    Set<Role> duplicates = Set.of(manager, manager.revise("旧名", null));
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> graph.replaceParents(child, List.of(1L), duplicates))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.UNKNOWN_ROLE_PARENT);
    assertThat(
            assertThrows(
                    DomainRuleViolation.class,
                    () -> graph.replaceParents(child, List.of(2L), Set.of(manager)))
                .rule())
        .isEqualTo(DomainRuleViolation.Rule.UNKNOWN_ROLE_PARENT);
  }

  /** 两条启用路径到达同一角色，另一路径因父级停用而隔断。 */
  @Test
  @DisplayName("TC-R41 DDD 候选排除对菱形去重，停用父角色不传播越界权限")
  void R41_stopsExclusionAtDisabledRolesAndDeduplicatesDiamonds() {
    ApplicationSystem system = new ApplicationSystem(1L, "docs", "文档", true);
    Permission permission =
        new Permission(8L, system, null, "view", "查看", Permission.Type.BUTTON, true, Set.of());
    Role source = new Role(1L, "SOURCE", "权限来源", null, true, Set.of(permission));
    Role left = new Role(2L, "LEFT", "左支", null, true, Set.of());
    Role right = new Role(3L, "RIGHT", "右支", null, true, Set.of());
    Role shared = new Role(4L, "BOTH", "双重继承", null, true, Set.of());
    Role disabled = new Role(5L, "OFF", "停用", null, false, Set.of());
    Role isolated = new Role(6L, "LEAF", "隔断的子角色", null, true, Set.of());
    RoleHierarchy graph =
        new RoleHierarchy(
            Map.of(1L, source, 2L, left, 3L, right, 4L, shared, 5L, disabled, 6L, isolated),
            Map.of(
                2L,
                Set.of(1L),
                3L,
                Set.of(1L),
                4L,
                Set.of(2L, 3L),
                5L,
                Set.of(1L),
                6L,
                Set.of(5L)));

    assertThat(graph.excludedCandidates(Set.of(8L), Set.of("rbac")))
        .containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
    assertThat(graph.dependantsOf(1L)).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L, 6L);
    assertThat(graph.withinPermissionSubset(isolated, Set.of(), Set.of("docs"))).isTrue();
    assertThat(graph.withinPermissionSubset(shared, Set.of(), Set.of("docs"))).isFalse();
    assertThat(graph.withinPermissionSubset(shared, Set.of(8L), Set.of("docs"))).isTrue();
  }
}
