package com.municipal.rbaccore.r13;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ProfileChanges;
import com.municipal.rbaccore.service.functional.core.ProfileChanges.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证工号优先核验，空白和重复手机号不产生额外查询。 */
class R13FunctionalIdentifiersTest {

  /** 工号优先核验，空白和重复手机号不产生额外查询。 */
  @Test
  @DisplayName("TC-R13 工号优先核验，空白和重复手机号不产生额外查询")
  void R13_Identifiers() {
    Identifier account = new Identifier("123", "工号");
    assertThat(ProfileChanges.identifiers(" 123 ", null)).containsExactly(account);
    assertThat(ProfileChanges.identifiers("123", "  ")).containsExactly(account);
    assertThat(ProfileChanges.identifiers("123", " 123 ")).containsExactly(account);
    assertThat(ProfileChanges.identifiers("123", " 456 "))
        .containsExactly(account, new Identifier("456", "手机号"));
  }
}
