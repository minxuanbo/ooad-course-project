package com.municipal.rbaccore.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 核对导入使用的真实密码编码器与来源读取器。 */
class R44ImportPasswordConfigurationTest {
  /** Bean工厂返回真实读取器和BCrypt，不能用固定摘要替换逐账号独立盐。 */
  @Test
  @DisplayName("TC-R44 生产密码Bean使用独立BCrypt盐且验证原始口令")
  void R44_ProductionBeansUseRealHashing() {
    ImportConfiguration configuration = new ImportConfiguration();
    assertNotNull(configuration.planner());
    PasswordEncoder encoder = configuration.passwordEncoder();
    String first = encoder.encode("test-password");
    String second = encoder.encode("test-password");
    assertNotEquals(first, second);
    assertTrue(encoder.matches("test-password", first));
    assertFalse(encoder.matches("wrong-password", first));
  }
}
