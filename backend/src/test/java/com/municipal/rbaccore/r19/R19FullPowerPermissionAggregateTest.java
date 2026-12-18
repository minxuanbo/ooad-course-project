package com.municipal.rbaccore.r19;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.municipal.rbaccore.service.fullpower.domain.model.ApiResource;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 用真实权限模型验证映射拒绝与修复前后的自身状态。 */
class R19FullPowerPermissionAggregateTest {

  /** 跨应用请求不能部分清除既有映射，合法替换原子更新自己的状态。 */
  @Test
  @DisplayName("TC-R19 满血权限拒绝异应用映射并允许完整合法修复")
  void R19_PermissionOwnsMappingAndPreservesStateOnRejection() {
    ApplicationSystem allowed = new ApplicationSystem(1L, "course", "课程", true);
    ApplicationSystem foreign = new ApplicationSystem(2L, "other", "其他", true);
    ApiResource old = new ApiResource(11L, allowed, new ApiResource.Route("GET", "/old"), true);
    ApiResource next = new ApiResource(12L, allowed, new ApiResource.Route("GET", "/new"), true);
    ApiResource invalid = new ApiResource(13L, foreign, new ApiResource.Route("GET", "/foreign"), true);
    Permission permission = Permission.restore(30L, allowed, null, "R", "读取",
        Permission.Type.API, true, Set.of(old, invalid));
    assertThat(permission.exportable()).isFalse();

    assertThatThrownBy(() -> permission.replaceApis(Set.of(next, invalid),
        List.of(new ApiResource.Key(12L), new ApiResource.Key(13L))))
        .isInstanceOfSatisfying(DomainRuleViolation.class,
            error -> assertThat(error.rule()).isEqualTo(DomainRuleViolation.Rule.INVALID_MAPPING));
    assertThat(permission.configuredApis()).containsExactlyInAnyOrder(old, invalid);

    assertThat(permission.replaceApis(Set.of(next), List.of(new ApiResource.Key(12L))))
        .isSameAs(permission);
    assertThat(permission.apis()).containsExactly(next);
    assertThat(permission.legacyForeignApis()).isEmpty();
    assertThat(permission.exportable()).isTrue();
    permission.changeAvailability(false);
    assertThat(permission.exportable()).isFalse();
    assertThat(permission.apis()).containsExactly(next);
  }
}
