package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.ddd.domain.model.ApiResource;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证权限聚合保存的映射始终属于同一应用。 */
class R19PermissionMappingAggregateTest extends AuthorizationFactsFixture {
  /** 领域状态修改入口应拒绝外应用 API，已保存的原映射不受影响。 */
  @Test
  @DisplayName("TC-R19 权限聚合拒绝替换为外应用 API")
  void R19_rejectsForeignApplicationMappings() {
    ApiResource original = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/users"), true);
    ApiResource foreign = new ApiResource(2L, other, new ApiResource.Route("GET", "/users"), true);
    Permission current = permission(9L, rbac, Set.of(original));

    DomainRuleViolation violation =
        assertThrows(
            DomainRuleViolation.class, () -> current.replaceApis(Set.of(original, foreign), 2));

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
            DomainRuleViolation.class, () -> current.replaceApis(Set.of(original), 2));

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

    Permission updated = current.replaceApis(Set.of(disabled), 1);
    Permission cleared = updated.replaceApis(Set.of(), 0);

    assertEquals(Set.of(original), current.apis());
    assertEquals(Set.of(disabled), updated.apis());
    assertEquals(Set.of(), cleared.apis());
  }
}
