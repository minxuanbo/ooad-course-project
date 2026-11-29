package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对权限目录和同应用的树及映射约束。 */
class R19PermissionTreePolicyTest extends AuthorizationFactsFixture {
  /** 父级所属系统和异常父链均在产生新值之前拒绝。 */
  @Test
  @DisplayName("TC-R19 权限树拒绝跨系统父级及不经过当前节点的既有循环")
  void R19_rejectsForeignParentsAndExistingCycle() {
    Permission current = permission(9L, rbac, Set.of());
    Permission foreign = menu(2L, other, null);
    assertThrows(DomainRuleViolation.class, () -> PermissionTreePolicy.revise(
        current, Map.of(2L, foreign), 2L, null, null));
    Permission first = menu(2L, rbac, 3L);
    Permission second = menu(3L, rbac, 2L);
    assertThrows(DomainRuleViolation.class, () -> PermissionTreePolicy.revise(
        current, Map.of(2L, first, 3L, second), 2L, null, null));
    assertNull(current.parentId());
    assertEquals("新名称", current.revise(null, "新名称", null, null).name());
    ApiResource api = new ApiResource(1L, rbac, new ApiResource.Route("GET", "/items"), true);
    assertSame(api, api.changeAvailability(null));
  }
}
