package com.municipal.rbaccore.service.structured.constraint;

import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Type;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 显式注册三种规则，新增处理器可在独立配置中注册。 */
@Configuration(proxyBeanMethods = false)
class StructuredConstraintTypes {
  /** 仅对持有规则组成员的主体应用非零下限。 */
  @Bean
  StructuredConstraintType structuredCardinality() {
    return new Handler(
        new Type("CARDINALITY", "基数", true, false),
        rule -> rule.maximum() != null && rule.maximum() <= rule.memberIds().size()
            && rule.requiredIds().isEmpty(),
        (rule, values) -> {
          long count = rule.memberIds().stream().filter(values::contains).count();
          int minimum = rule.minimum() == null ? 0 : rule.minimum();
          return count == 0 || (count >= minimum && count <= rule.maximum());
        });
  }

  /** 同一主体只可保留互斥组中的一个成员。 */
  @Bean
  StructuredConstraintType structuredMutex() {
    return new Handler(
        new Type("MUTEX", "互斥", false, false),
        rule -> rule.memberIds().size() >= 2 && rule.requiredIds().isEmpty() && noBounds(rule),
        (rule, values) -> rule.memberIds().stream().filter(values::contains).limit(2).count() < 2);
  }

  /** 任一触发成员出现时要求必需集合全部存在。 */
  @Bean
  StructuredConstraintType structuredCorequisite() {
    return new Handler(
        new Type("COREQUISITE", "共现", false, true),
        rule -> !rule.requiredIds().isEmpty() && noBounds(rule),
        (rule, values) -> rule.memberIds().stream().noneMatch(values::contains)
            || values.containsAll(rule.requiredIds()));
  }

  /** 无基数输入的规则应省略上下限。 */
  private boolean noBounds(Definition rule) {
    return rule.minimum() == null && rule.maximum() == null;
  }

  /** 将各类型的声明、参数校验和判定置于同一个注册项。 */
  @RequiredArgsConstructor
  static class Handler implements StructuredConstraintType {
    private final Type type;
    private final Predicate<Definition> input;
    private final BiPredicate<Definition, Set<Long>> decision;

    /** 稳定的类型描述用于注册和表单读取。 */
    @Override
    public Type type() {
      return type;
    }

    /** 参数不合法时不允许规则入库。 */
    @Override
    public boolean accepts(Definition rule) {
      return input.test(rule);
    }

    /** 从服务读取的完整配置进行判定。 */
    @Override
    public boolean permits(Definition rule, Set<Long> values) {
      return decision.test(rule, values);
    }
  }
}
