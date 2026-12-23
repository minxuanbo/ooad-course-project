package com.municipal.rbaccore.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 运行、导入和授权入口只能选择项目交付的三套业务实现。 */
class R47StrategyCatalogTest {
  /** 新增或移除实现必须同时复核运行入口与测试矩阵。 */
  @Test
  @DisplayName("TC-R47 策略目录仅含结构化、领域驱动和满血模型")
  void R47_supportedStrategiesMatchDelivery() {
    assertThat(BackendStrategy.values())
        .extracting(Enum::name)
        .containsExactlyInAnyOrder("STRUCTURED", "DDD", "FULLPOWER");
  }
}
