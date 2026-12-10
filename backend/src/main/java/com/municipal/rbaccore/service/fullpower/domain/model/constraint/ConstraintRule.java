package com.municipal.rbaccore.service.fullpower.domain.model.constraint;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import java.util.List;
import java.util.Set;

/** 授权规则聚合，判定针对一个主体去重后的配置集合。 */
public record ConstraintRule(
    Long id,
    String name,
    Relation relation,
    String type,
    List<Long> memberIds,
    List<Long> requiredIds,
    Integer minimum,
    Integer maximum) {
  /** 规则应用于员工持有角色或角色持有权限。 */
  public enum Relation {
    USER_ROLE,
    ROLE_PERMISSION
  }

  /** 构建独立于可变请求和持久化集合的规则快照。 */
  public ConstraintRule {
    name = name.strip();
    memberIds = List.copyOf(memberIds);
    requiredIds = List.copyOf(requiredIds);
  }

  /** 由注册处理器检查定义的规模和参数。 */
  public boolean accepts(ConstraintRuleType ruleType) {
    return ruleType.accepts(this);
  }

  /** 写后配置若不满足规则，由调用者决定如何报告冲突。 */
  public boolean rejects(ConstraintRuleType ruleType, Set<Long> members) {
    return !ruleType.permits(this, members);
  }

  /** 规则自身选择主体方向并产生稳定的首个领域冲突。 */
  public void requireSatisfiedBy(ConstraintMemberships configuration, ConstraintRuleType ruleType) {
    configuration.violation(this, ruleType).ifPresent(subject -> {
      String label = relation == Relation.USER_ROLE ? "员工" : "角色";
      throw new DomainRuleViolation(DomainRuleViolation.Rule.RBAC_CONSTRAINT_VIOLATION,
          "约束「" + name + "」与" + label + " #" + subject + " 的配置冲突");
    });
  }

  /** 未显式给出上下限时可按固定规则解释。 */
  public boolean omitsBounds() {
    return minimum == null && maximum == null;
  }
}
