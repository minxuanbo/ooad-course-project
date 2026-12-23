package com.municipal.rbaccore.r24;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleInheritance;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 直接验证独立函数式策略的不可变父图及有效来源。 */
class R24FunctionalRoleInheritanceTest {

  /** 菱形配置去重，停用或不适用的分支仍可能由另一有效分支绕过。 */
  @Test
  @DisplayName("TC-R24 函数式来源按启用状态和任职部门筛选完整路径")
  void R24_RolesRespectPathsAndDepartmentOverrides() {
    HashSet<Long> parents = new HashSet<>(Set.of(2L, 3L));
    RoleInheritance graph = new RoleInheritance(Map.of(1L, parents, 2L, Set.of(4L), 3L, Set.of(4L)));
    parents.clear();
    RoleAccess.Scope enabled = new RoleAccess.Scope(true, false, null, Map.of());
    Map<Long, RoleAccess.Scope> roles = Map.of(
        1L, enabled, 2L, new RoleAccess.Scope(false, false, null, Map.of()),
        3L, enabled, 4L, new RoleAccess.Scope(true, true, 20L, Map.of(30L, false)));

    assertThat(graph.configured(Set.of(1L))).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
    assertThat(RoleAccess.sources(true, 30L, Set.of(20L, 30L), Set.of(1L), roles, graph))
        .singleElement().satisfies(source -> assertThat(source.contributors()).containsExactly(1L, 3L));
    assertThat(RoleAccess.sources(true, 31L, Set.of(20L, 31L), Set.of(1L), roles, graph))
        .singleElement().satisfies(source -> assertThat(source.contributors()).containsExactly(1L, 3L, 4L));
    assertThat(RoleAccess.sources(false, 31L, Set.of(20L), Set.of(1L), roles, graph)).isEmpty();
    assertThatThrownBy(() -> graph.edges().get(1L).clear()).isInstanceOf(UnsupportedOperationException.class);
  }

  /** 配置图防环不受当前启用范围影响。 */
  @Test
  @DisplayName("TC-R24 函数式父边拒绝自环和跨层环")
  void R24_CycleDetectionUsesTheConfiguredGraph() {
    RoleInheritance graph = new RoleInheritance(Map.of(2L, Set.of(3L), 3L, Set.of(4L)));
    assertThat(graph.planned(2L, Set.of(4L))).containsExactly(2L);
    assertThat(graph.planned(2L, Set.of(3L, 4L))).containsExactly(2L, 3L, 4L);
    assertThat(graph.wouldCycle(4L, Set.of(4L))).isTrue();
    assertThat(graph.wouldCycle(4L, Set.of(2L))).isTrue();
    assertThat(graph.wouldCycle(1L, Set.of(2L, 3L))).isFalse();
    assertThat(graph.wouldCycle(1L, Set.of())).isFalse();
  }

  /** 校验父角色集合时不能用数量相等替代实际编号相等。 */
  @Test
  @DisplayName("TC-R24 父边先按编号核对，区分全部清空、缺失父项和错误替换")
  void R24_resolvesParentIdsBeforeReadingGraph() {
    assertThat(RoleInheritance.resolve(List.of(), Set.of())).contains(Set.of());
    assertThat(RoleInheritance.resolve(List.of(2L), Set.of(3L))).isEmpty();
    assertThat(RoleInheritance.resolve(List.of(2L, 2L), Set.of(2L))).isEmpty();
  }
}
