package com.municipal.rbaccore.service.fullpower.domain.model.constraint;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainRuleViolation;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** 授权规则聚合，判定针对一个主体去重后的配置集合。 */
public record ConstraintRule(
    Long id,
    String name,
    Relation relation,
    String type,
    List<Long> memberIds,
    List<Long> requiredIds,
    Integer minimum,
    Integer maximum,
    Scope scope,
    List<Long> scopeIds) {
  /** 只筛选承担约束的员工或角色，与参与规则计算的成员区分。 */
  public enum Scope {
    ALL,
    INCLUDE,
    EXCLUDE,
    DEPARTMENT
  }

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
    scopeIds = List.copyOf(scopeIds);
  }

  /** 对完整配置中的主体筛选一次，避免将被排除的角色从其他角色的继承链中删去。 */
  Predicate<Long> subjects(ConstraintMemberships configuration) {
    return switch (scope) {
      case ALL -> subject -> true;
      case INCLUDE -> scopeIds::contains;
      case EXCLUDE -> Predicate.not(scopeIds::contains);
      case DEPARTMENT -> configuration.employeesUnder(scopeIds);
    };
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
      throw new Conflict(subject, configuration.contributions(this, subject));
    });
  }

  /** 在失败配置仍存在时固化主体与贡献来源，不让领域层接触 HTTP 或持久层名称。 */
  public static final class Conflict extends DomainRuleViolation {
    private final Long subject;
    private final Map<Long, Set<Long>> sources;

    /** 记录发生冲突的主体及其各项授权的来源。 */
    private Conflict(Long subject, Map<Long, Set<Long>> sources) {
      super(Rule.RBAC_CONSTRAINT_VIOLATION, "授权配置与规则冲突");
      this.subject = subject;
      this.sources = sources;
    }

    /** 首个不符合规则的授权主体。 */
    public Long subject() {
      return subject;
    }

    /** 当前规则判定使用的授予来源。 */
    public Map<Long, Set<Long>> sources() {
      return sources;
    }
  }

  /** 未显式给出上下限时可按固定规则解释。 */
  public boolean omitsBounds() {
    return minimum == null && maximum == null;
  }
}
