package com.municipal.rbaccore.r19;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationConfiguration;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationConfiguration.Configuration;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationConfiguration.Grant;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationConfiguration.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationConfiguration.RoleOption;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission.Type;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 复核已保存配置时不得修改应用状态或已授角色。 */
class R19FullPowerSavedConfigurationTest {

  /** 两份配置只改变登录权限的启用状态，保留已授角色。 */
  private ApplicationConfiguration configurations(boolean enabled) {
    ApplicationSystem app =
        new ApplicationSystem(3L, "docs", "文档", false);
    Permission login = new Permission("login", "登录", Type.BUTTON, null, enabled, List.of());
    Configuration configuration =
        new Configuration(
            "https://docs.example",
            "login",
            List.of(),
            List.of(login),
            List.of(new Grant(4L, List.of("login"))));
    return new ApplicationConfiguration(
        app, configuration, List.of(new RoleOption(4L, "READER", "读者", "GLOBAL_CUSTOM", true)));
  }

  /** 只有已保存的有效配置能使应用启用。 */
  @Test
  @DisplayName("TC-R19 校验配置不改变应用启停和角色授权，登录项失效时拒绝")
  void R19_activatesOnlyValidSavedConfigurations() {
    ApplicationConfiguration valid = configurations(true);
    Configuration before = valid.configuration();
    valid.requireValidSaved();
    assertThat(valid.application().enabled()).isFalse();
    assertThat(valid.application().revise(null, true).enabled()).isTrue();
    assertThat(valid.configuration()).isSameAs(before);
    assertThat(valid.configuration().roleGrants()).containsExactly(new Grant(4L, List.of("login")));

    ApplicationConfiguration invalid = configurations(false);
    assertThat(assertThrows(DomainRuleViolation.class, invalid::requireValidSaved).rule())
        .isEqualTo(DomainRuleViolation.Rule.APPLICATION_CONFIGURATION_INVALID);
    assertThat(invalid.application().enabled()).isFalse();
  }
}
