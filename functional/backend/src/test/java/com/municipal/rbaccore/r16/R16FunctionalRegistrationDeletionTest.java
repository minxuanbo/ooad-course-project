package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.DeletionDecision;
import com.municipal.rbaccore.service.functional.core.DeletionDecision.Registration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立函数式决策只依赖输入值，检查多项冲突的优先级。 */
class R16FunctionalRegistrationDeletionTest {
  /** 无登记附属记录也能删除，预置保护优先于具体业务占用。 */
  @Test
  @DisplayName("TC-R16 空登记可删除，多项冲突时先说明预置保护再说明授权")
  void R16_prioritizeRegistrationProtection() {
    Registration empty = new Registration("new", 0, 0, 0, 0, 0, 0, 0);
    Registration reserved = new Registration("books", 1, 1, 2, 1, 1, 1, 1);
    Registration granted = new Registration("books", 0, 1, 2, 1, 1, 1, 1);
    assertTrue(DeletionDecision.application(empty).isEmpty());
    assertEquals("APPLICATION_PROTECTED", DeletionDecision.application(reserved).orElseThrow().code());
    assertTrue(DeletionDecision.application(granted).orElseThrow().message().contains("角色"));
  }
}
