package com.municipal.rbaccore.r47;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.ProfileChanges;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的本人沿用手机号可保存但命中其他账号时拒绝。 */
class R47FunctionalPhoneOwnershipTest {
  /** 本人沿用手机号可保存但命中其他账号时拒绝。 */
  @Test
  @DisplayName("TC-R47 本人沿用手机号可保存但命中其他账号时拒绝")
  void R47_phoneOwnership() {
    assertTrue(ProfileChanges.phoneAvailable(5L, List.of()));
    assertTrue(ProfileChanges.phoneAvailable(5L, List.of(5L)));
    assertFalse(ProfileChanges.phoneAvailable(5L, List.of(5L, 6L)));
    assertFalse(ProfileChanges.phoneAvailable(5L, List.of(6L)));
  }
}
