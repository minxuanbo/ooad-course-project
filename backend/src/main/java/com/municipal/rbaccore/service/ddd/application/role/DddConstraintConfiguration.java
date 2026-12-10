package com.municipal.rbaccore.service.ddd.application.role;

import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRuleType;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.StandardConstraintTypes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 为当前 DDD 策略装配领域规则，领域对象保持独立。 */
@Configuration(proxyBeanMethods = false)
class DddConstraintConfiguration {
  /** 提供基数规则。 */
  @Bean
  ConstraintRuleType dddCardinality() {
    return new StandardConstraintTypes.Cardinality();
  }

  /** 提供互斥规则。 */
  @Bean
  ConstraintRuleType dddMutex() {
    return new StandardConstraintTypes.Mutex();
  }

  /** 提供共现规则。 */
  @Bean
  ConstraintRuleType dddCorequisite() {
    return new StandardConstraintTypes.Corequisite();
  }
}
