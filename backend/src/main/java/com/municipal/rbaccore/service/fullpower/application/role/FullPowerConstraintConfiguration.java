package com.municipal.rbaccore.service.fullpower.application.role;

import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.StandardConstraintTypes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 为当前满血策略装配领域规则，领域对象保持独立。 */
@Configuration(proxyBeanMethods = false)
class FullPowerConstraintConfiguration {
  /** 提供基数规则。 */
  @Bean
  ConstraintRuleType fullPowerCardinality() {
    return new StandardConstraintTypes.Cardinality();
  }

  /** 提供互斥规则。 */
  @Bean
  ConstraintRuleType fullPowerMutex() {
    return new StandardConstraintTypes.Mutex();
  }

  /** 提供共现规则。 */
  @Bean
  ConstraintRuleType fullPowerCorequisite() {
    return new StandardConstraintTypes.Corequisite();
  }
}
