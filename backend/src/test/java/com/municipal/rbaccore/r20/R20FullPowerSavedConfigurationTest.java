package com.municipal.rbaccore.r20;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationOnboarding;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationOnboarding.Configuration;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationOnboarding.Grant;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationOnboarding.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationOnboarding.RoleOption;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission.Type;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 使用已保存配置启用应用时仍要重验登录资格，不能改写任何角色授权。 */
class R20FullPowerSavedConfigurationTest {

  /** 两份配置只改变登录权限的启用状态，保留已授角色。 */
  private ApplicationOnboarding onboarding(boolean enabled) {
    ApplicationSystem app =
        new ApplicationSystem(3L, "docs", "文档", false, ApplicationSystem.Connection.PENDING);
    Permission login = new Permission("login", "登录", Type.BUTTON, null, enabled, List.of());
    Configuration configuration =
        new Configuration(
            "https://docs.example",
            "login",
            List.of(),
            List.of(login),
            List.of(),
            List.of(new Grant(4L, List.of("login"))));
    return new ApplicationOnboarding(
        app, configuration, List.of(new RoleOption(4L, "READER", "读者", "GLOBAL_CUSTOM", true)));
  }

  /** 只有已保存的有效配置能使应用成为已接入状态。 */
  @Test
  @DisplayName("TC-R20 沿用已保存的登录定义与角色授权，登录项失效则不改变接入状态")
  void R20_activatesOnlyValidSavedConfigurations() {
    ApplicationOnboarding valid = onboarding(true);
    Configuration before = valid.configuration();
    valid.activateSaved();
    assertThat(valid.application().enabled()).isTrue();
    assertThat(valid.application().connected()).isTrue();
    assertThat(valid.configuration()).isSameAs(before);
    assertThat(valid.configuration().roleGrants()).containsExactly(new Grant(4L, List.of("login")));

    ApplicationOnboarding invalid = onboarding(false);
    assertThat(assertThrows(DomainRuleViolation.class, invalid::activateSaved).rule())
        .isEqualTo(DomainRuleViolation.Rule.ONBOARDING_INVALID);
    assertThat(invalid.application().enabled()).isFalse();
    assertThat(invalid.application().connected()).isFalse();
  }
}
