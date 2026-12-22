package com.municipal.rbaccore.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** 核对生产和隔离测试环境使用各自的 BCrypt 强度。 */
class R40RuntimePasswordConfigurationTest {
  /** 生产口令哈希不能沿用隔离测试配置的低成本设置。 */
  @Test
  @DisplayName("TC-R40 生产和隔离测试使用各自的 BCrypt 强度")
  void R40_RuntimePasswordStrengthDependsOnProfile() {
    RuntimeConfiguration configuration = new RuntimeConfiguration();
    MockEnvironment production = new MockEnvironment();
    MockEnvironment isolatedTest = new MockEnvironment();
    isolatedTest.setActiveProfiles("core-http-test");
    assertEquals("10", configuration.passwordEncoder(production)
        .encode("test-only-password").substring(4, 6));
    assertEquals("04", configuration.passwordEncoder(isolatedTest)
        .encode("test-only-password").substring(4, 6));
  }
}
