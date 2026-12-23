package com.municipal.rbaccore.r31;

import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRuleType;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.structured.constraint.StructuredConstraintType;
import java.util.List;
import java.util.Set;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** 新类型只需要提供对应策略的实现和注册方式。 */
@TestConfiguration(proxyBeanMethods = false)
class ConstraintExtensionFixture {
  /** Structured 使用脚本处理器注册额外规则。 */
  @Bean
  StructuredConstraintType structuredOdd() {
    return new StructuredConstraintType() {
      /** 新类型可由目录发现。 */
      @Override
      public RoleConstraintUseCase.Type type() {
        return new RoleConstraintUseCase.Type("PICK_ODD", "奇数组合", true, false);
      }

      /** 测试扩展只接受成员集合。 */
      @Override
      public boolean accepts(RoleConstraintUseCase.Definition rule) {
        return rule.requiredIds().isEmpty();
      }

      /** 零项不参与，参与主体只能持有奇数个。 */
      @Override
      public boolean permits(RoleConstraintUseCase.Definition rule, Set<Long> members) {
        return oddOrAbsent(rule.memberIds(), members, rule.minimum() != null);
      }
    };
  }

  /** DDD 运行时注册独立的领域规则。 */
  @Bean
  ConstraintRuleType dddOdd() {
    return new ConstraintRuleType() {
      /** 新注册规则有独立的稳定编码。 */
      @Override
      public Description description() {
        return new Description("PICK_ODD", "奇数组合", true, false);
      }

      /** 测试扩展只接受成员集合。 */
      @Override
      public boolean accepts(ConstraintRule rule) {
        return rule.requiredIds().isEmpty();
      }

      /** 由领域配置闭包提供成员集合。 */
      @Override
      public boolean permits(ConstraintRule rule, Set<Long> members) {
        return oddOrAbsent(rule.memberIds(), members, rule.minimum() != null);
      }
    };
  }

  /** 满血策略另外注册其领域类型，由规则实例在提交前调用。 */
  @Bean
  com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType fullpowerOdd() {
    return new com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType() {
      /** 保留相同公共标识，测试只比较结果。 */
      @Override
      public Description description() {
        return new Description("PICK_ODD", "奇数组合", true, false);
      }

      /** 只接受不带必需集合的定义。 */
      @Override
      public boolean accepts(
          com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule rule) {
        return rule.requiredIds().isEmpty();
      }

      /** 从当前静态配置闭包判断参与者成员数量。 */
      @Override
      public boolean permits(
          com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule rule,
          Set<Long> members) {
        return oddOrAbsent(rule.memberIds(), members, rule.minimum() != null);
      }
    };
  }

  /** 测试夹具共享扩展期望，生产处理器仍各自实现。 */
  private boolean oddOrAbsent(List<Long> group, Set<Long> members, boolean nonempty) {
    long size = group.stream().filter(members::contains).count();
    return (!nonempty && size == 0) || size % 2 == 1;
  }
}
