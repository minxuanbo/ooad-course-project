package com.municipal.rbaccore.r16;

import static org.assertj.core.api.Assertions.assertThat;

import com.municipal.rbaccore.service.functional.core.ApplicationUpdate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 独立验证启用才复核配置，外部地址清空与省略含义不同，内置应用拒绝地址。 */
class R16FunctionalApplicationUpdateTest {

  /** 启用才复核配置，外部地址清空与省略含义不同，内置应用拒绝地址。 */
  @Test
  @DisplayName("TC-R16 启用才复核配置，外部地址清空与省略含义不同，内置应用拒绝地址")
  void R16_ApplicationUpdate() {
    assertThat(ApplicationUpdate.plan("course", true, null)).isEqualTo(new ApplicationUpdate(true, true, false));
    assertThat(ApplicationUpdate.plan("course", null, "")).isEqualTo(new ApplicationUpdate(true, false, false));
    assertThat(ApplicationUpdate.plan("course", false, null)).isEqualTo(new ApplicationUpdate(false, false, false));
    assertThat(ApplicationUpdate.plan("rbac", true, null)).isEqualTo(new ApplicationUpdate(false, false, false));
    assertThat(ApplicationUpdate.plan("rbac", false, "/")).isEqualTo(new ApplicationUpdate(false, false, true));
  }
}
