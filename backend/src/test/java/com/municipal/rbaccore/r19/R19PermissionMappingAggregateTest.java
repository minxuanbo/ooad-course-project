package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.ApiResource;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证权限聚合保存的映射始终属于同一应用。 */
class R19PermissionMappingAggregateTest extends AuthorizationFactsFixture {
  /** 直接构造也不能产生包含跨应用映射的权限状态。 */
  @Test
  @DisplayName("TC-R19 权限构造入口拒绝跨应用 API")
  void R19_rejectsForeignMappingsWhenConstructed() {
    ApiResource foreign = new ApiResource(2L, other, new ApiResource.Route("GET", "/users"), true);

    DomainRuleViolation violation =
        assertThrows(DomainRuleViolation.class, () -> permission(9L, rbac, Set.of(foreign)));

    assertEquals(DomainRuleViolation.Rule.INVALID_MAPPING, violation.rule());
  }

  /** 领域状态修改入口应拒绝外应用 API，已保存的原映射不受影响。 */
  @Test
  @DisplayName("TC-R19 权限聚合拒绝替换为外应用 API")
  void R19_rejectsForeignApplicationMappings() {
    ApiResource original = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/users"), true);
    ApiResource foreign = new ApiResource(2L, other, new ApiResource.Route("GET", "/users"), true);
    Permission current = permission(9L, rbac, Set.of(original));

    DomainRuleViolation violation =
        assertThrows(
            DomainRuleViolation.class,
            () ->
                current.replaceApis(
                    Set.of(original, foreign),
                    Set.of(new ApiResource.Key(1L), new ApiResource.Key(2L))));

    assertEquals(DomainRuleViolation.Rule.INVALID_MAPPING, violation.rule());
    assertEquals(Set.of(original), current.apis());
  }

  /** 仓储只解析部分候选时，不能以缺项结果覆盖原映射。 */
  @Test
  @DisplayName("TC-R19 权限聚合拒绝不完整的映射解析结果")
  void R19_rejectsIncompleteMappingSelections() {
    ApiResource original = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/users"), true);
    Permission current = permission(9L, rbac, Set.of(original));

    DomainRuleViolation violation =
        assertThrows(
            DomainRuleViolation.class,
            () ->
                current.replaceApis(
                    Set.of(original), Set.of(new ApiResource.Key(1L), new ApiResource.Key(2L))));

    assertEquals(DomainRuleViolation.Rule.INVALID_MAPPING, violation.rule());
    assertEquals(Set.of(original), current.apis());
  }

  /** 停用的同应用 API 可保存在配置中，显式空集合仍可清空映射。 */
  @Test
  @DisplayName("TC-R19 权限聚合支持配置停用 API 和清空映射")
  void R19_acceptsDisabledResourcesAndExplicitEmptySelections() {
    ApiResource original = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/users"), true);
    ApiResource disabled = new ApiResource(2L, rbac, new ApiResource.Route("PUT", "/users"), false);
    Permission current = permission(9L, rbac, Set.of(original));

    Permission updated = current.replaceApis(Set.of(disabled), Set.of(new ApiResource.Key(2L)));
    Permission cleared = updated.replaceApis(Set.of(), Set.of());

    assertEquals(Set.of(original), current.apis());
    assertEquals(Set.of(disabled), updated.apis());
    assertEquals(Set.of(), cleared.apis());
  }

  /** 相同数量的解析值仍必须精确对应请求的 API 标识。 */
  @Test
  @DisplayName("TC-R19 同数量但不同标识不能替换映射")
  void R19_rejectsIncorrectApiIdentities() {
    ApiResource actual = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/users"), true);
    Permission current = permission(9L, rbac, Set.of(actual));

    assertEquals(
        DomainRuleViolation.Rule.INVALID_MAPPING,
        assertThrows(
                DomainRuleViolation.class,
                () -> current.replaceApis(Set.of(actual), Set.of(new ApiResource.Key(2L))))
            .rule());
    assertThrows(
        DomainRuleViolation.class,
        () ->
            current.replaceApis(
                Set.of(actual), List.of(new ApiResource.Key(1L), new ApiResource.Key(1L))));
    ApiResource duplicate = new ApiResource(1L, rbac, new ApiResource.Route("PUT", "/users"), true);
    assertThrows(
        DomainRuleViolation.class,
        () ->
            current.replaceApis(
                Set.of(actual, duplicate),
                List.of(new ApiResource.Key(1L), new ApiResource.Key(1L))));
    assertEquals(Set.of(actual), current.apis());
  }
}
