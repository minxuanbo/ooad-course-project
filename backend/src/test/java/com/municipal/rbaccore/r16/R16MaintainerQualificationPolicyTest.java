package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.shared.AuthorizationFactsFixture;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对并发修改和最后维护者保护。 */
class R16MaintainerQualificationPolicyTest extends AuthorizationFactsFixture {
  /** 维护者必须启用且直属可信根，级别足够不能弥补错误归属。 */
  @Test
  @DisplayName("TC-R16 停用管理员和非可信根管理员不能作为最后维护者")
  void R16_requiresEnabledRootAdministrator() {
    assertFalse(MaintenancePolicy.qualifies(facts(false, root, Set.of()), 1L, Set.of()));
    Department child = new Department(2L, "child", "部门", 1L, Department.Type.DEPARTMENT, false);
    assertFalse(MaintenancePolicy.qualifies(facts(true, child, Set.of()), 1L, Set.of()));
    assertTrue(MaintenancePolicy.qualifies(facts(true, root, Set.of()), 1L, Set.of()));
  }
}
