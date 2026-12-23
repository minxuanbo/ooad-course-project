package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.functional.core.ApplicationConfigurationDecision;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Permission;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对函数式应用登记时的登录定义和可选入口。 */
class R16FunctionalApplicationRegistrationTest {
  /** 登录资格在顶层独立启用，不附带任何接口授权。 */
  @Test
  @DisplayName("TC-R16 新建应用的固定登录资格独立于业务接口")
  void R16_initialLoginHasNoParentOrApis() {
    assertEquals(
        new Permission("LOGIN", "登录应用", "MENU", null, true, List.of()),
        ApplicationConfigurationDecision.initialLogin());
  }

  /** 空地址不生成跳转链接，有效地址仅去除首尾空白。 */
  @Test
  @DisplayName("TC-R16 应用入口区分空白地址和包含查询参数的有效地址")
  void R16_normalizeEntryAddress() {
    assertNull(ApplicationConfigurationDecision.address(null));
    assertNull(ApplicationConfigurationDecision.address(""));
    assertNull(ApplicationConfigurationDecision.address("  "));
    String url = "https://library.example:8443/home?tab=books";
    assertEquals(url, ApplicationConfigurationDecision.address(" " + url + " "));
  }
}
