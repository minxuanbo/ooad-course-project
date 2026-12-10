package com.municipal.rbaccore.service.functional.constraint;

import com.municipal.rbaccore.service.functional.core.ConstraintRules;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Type;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 将纯规则函数及对应输入约定注册到本策略。 */
@Configuration(proxyBeanMethods = false)
class FunctionalConstraintTypes {

  /** 基数允许不参加规则组的主体持有零项。 */
  @Bean
  FunctionalConstraintType functionalCardinality() {
    return new FunctionalConstraintType(
        new Type("CARDINALITY", "基数", true, false),
        rule -> rule.maximum() != null && rule.maximum() <= rule.memberIds().size()
            && rule.requiredIds().isEmpty(),
        ConstraintRules::permitsCardinality);
  }

  /** 互斥只接受成员组，同一主体至多选择一项。 */
  @Bean
  FunctionalConstraintType functionalMutex() {
    return new FunctionalConstraintType(
        new Type("MUTEX", "互斥", false, false),
        rule -> rule.memberIds().size() >= 2 && rule.requiredIds().isEmpty() && noBounds(rule),
        ConstraintRules::permitsMutex);
  }

  /** 有触发成员才要求必需集合全部存在。 */
  @Bean
  FunctionalConstraintType functionalCorequisite() {
    return new FunctionalConstraintType(
        new Type("COREQUISITE", "共现", false, true),
        rule -> !rule.requiredIds().isEmpty() && noBounds(rule),
        ConstraintRules::permitsCorequisite);
  }

  /** 不接受上下限的规则要求这两个参数都省略。 */
  private boolean noBounds(Definition rule) {
    return rule.minimum() == null && rule.maximum() == null;
  }
}
