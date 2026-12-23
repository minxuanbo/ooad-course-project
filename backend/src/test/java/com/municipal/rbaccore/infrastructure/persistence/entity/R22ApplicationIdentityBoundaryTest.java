package com.municipal.rbaccore.infrastructure.persistence.entity;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 核对已持久化应用的身份比较。 */
class R22ApplicationIdentityBoundaryTest {
  /** 同名不代表同实体；不同JPA实例仍按持久化主键判断同一身份。 */
  @Test
  @DisplayName("TC-R22 系统身份按持久化ID比较，null和同名新对象不冒充同实体")
  void R22_ApplicationIdentityUsesPersistedId() {
    ApplicationSystemEntity first = new ApplicationSystemEntity("rbac", "权限系统");
    ApplicationSystemEntity second = new ApplicationSystemEntity("rbac", "同名来源");
    assertFalse(first.sameIdentity(null));
    assertTrue(first.sameIdentity(first));
    assertFalse(first.sameIdentity(second));
    ReflectionTestUtils.setField(first, "id", 1L);
    ReflectionTestUtils.setField(second, "id", 1L);
    assertTrue(first.sameIdentity(second));
    ReflectionTestUtils.setField(second, "id", 2L);
    assertFalse(first.sameIdentity(second));
  }
}
