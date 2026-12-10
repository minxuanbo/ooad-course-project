package com.municipal.rbaccore.service.fullpower.domain.model.constraint;

import java.util.Set;

/** RBAC2 的三个独立规则类型，可与自定义实现并列注册。 */
public final class StandardConstraintTypes {
  private StandardConstraintTypes() {}

  /** 在参与规则组的主体上限制实际配置成员数。 */
  public static class Cardinality implements ConstraintRuleType {
    /** 声明基数表单提供上下限字段。 */
    @Override
    public Description description() {
      return new Description("CARDINALITY", "基数", true, false);
    }

    /** 可配置下限必须有上限，且上限不超出成员组规模。 */
    @Override
    public boolean accepts(ConstraintRule rule) {
      return rule.requiredIds().isEmpty()
          && rule.maximum() != null && rule.maximum() <= rule.memberIds().size();
    }

    /** 零个成员的主体尚未参与该组，其余主体满足包含边界的限制。 */
    @Override
    public boolean permits(ConstraintRule rule, Set<Long> members) {
      long count = rule.memberIds().stream().filter(members::contains).count();
      if (count == 0) {
        return true;
      }
      return count <= rule.maximum() && (rule.minimum() == null || count >= rule.minimum());
    }
  }

  /** 同一个主体可以选择互斥组中的任意一项。 */
  public static class Mutex implements ConstraintRuleType {
    /** 互斥固定使用一个成员的上限。 */
    @Override
    public Description description() {
      return new Description("MUTEX", "互斥", false, false);
    }

    /** 互斥组至少登记两项。 */
    @Override
    public boolean accepts(ConstraintRule rule) {
      return rule.memberIds().size() > 1 && rule.requiredIds().isEmpty() && rule.omitsBounds();
    }

    /** 发现第二项时立即拒绝。 */
    @Override
    public boolean permits(ConstraintRule rule, Set<Long> members) {
      boolean found = false;
      for (Long id : rule.memberIds()) {
        if (members.contains(id)) {
          if (found) {
            return false;
          }
          found = true;
        }
      }
      return true;
    }
  }

  /** 一个触发成员要求配置全部配套成员。 */
  public static class Corequisite implements ConstraintRuleType {
    /** 共现规则允许额外选择必需成员。 */
    @Override
    public Description description() {
      return new Description("COREQUISITE", "共现", false, true);
    }

    /** 必需成员非空，且与触发组区分。 */
    @Override
    public boolean accepts(ConstraintRule rule) {
      return !rule.requiredIds().isEmpty() && rule.omitsBounds();
    }

    /** 对未触发的配置不附加其他要求。 */
    @Override
    public boolean permits(ConstraintRule rule, Set<Long> members) {
      return members.containsAll(rule.requiredIds())
          || rule.memberIds().stream().noneMatch(members::contains);
    }
  }
}
