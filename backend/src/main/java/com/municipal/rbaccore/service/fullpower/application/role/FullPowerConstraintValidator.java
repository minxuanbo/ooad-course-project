package com.municipal.rbaccore.service.fullpower.application.role;

import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintMemberships;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType.Description;
import com.municipal.rbaccore.service.fullpower.domain.repository.ConstraintRuleRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.error.ConstraintConflict;
import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Scope;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 调用分派到注册的领域类型，应用层统一翻译冲突。 */
@Component
public class FullPowerConstraintValidator {
  private final ConstraintRuleRepository rules;
  private final ConstraintMembershipGateway queries;
  private final Map<String, ConstraintRuleType> types;

  /** 注册编码必须唯一。 */
  public FullPowerConstraintValidator(
      ConstraintRuleRepository rules,
      ConstraintMembershipGateway queries,
      List<ConstraintRuleType> registrations) {
    this.rules = rules;
    this.queries = queries;
    types = registrations.stream().collect(
        Collectors.toUnmodifiableMap(type -> type.description().code(), Function.identity()));
  }

  /** 对外列出当前策略注册的输入能力。 */
  List<Description> descriptions() {
    return types.values().stream().map(ConstraintRuleType::description)
        .sorted(Comparator.comparing(Description::code)).toList();
  }

  /** 注册类型定义自己可接收的参数。 */
  void validateDefinition(ConstraintRule rule) {
    if (!rule.accepts(type(rule.type()))) {
      throw BusinessException.bad("INVALID_ARGUMENT", "规则成员和参数不符合该约束类型");
    }
  }

  /** 锁后读回即将提交的配置，只在存在规则时构造领域闭包。 */
  public void validateCurrent() {
    List<ConstraintRule> configured = rules.all();
    if (configured.isEmpty()) {
      return;
    }
    Set<ConstraintRule.Relation> relations = configured.stream()
        .map(ConstraintRule::relation).collect(Collectors.toSet());
    boolean byDepartment = configured.stream()
        .anyMatch(rule -> rule.scope() == ConstraintRule.Scope.DEPARTMENT);
    ConstraintMemberships memberships = new ConstraintMemberships(
        relations.contains(ConstraintRule.Relation.USER_ROLE) ? queries.userRoles() : Map.of(),
        relations.contains(ConstraintRule.Relation.ROLE_PERMISSION) ? queries.rolePermissions() : Map.of(),
        queries.roleParents(),
        byDepartment ? queries.userDepartments() : Map.of(),
        byDepartment ? queries.departmentParents() : Map.of());
    for (ConstraintRule rule : configured) {
      try {
        rule.requireSatisfiedBy(memberships, type(rule.type()));
      } catch (ConstraintRule.Conflict conflict) {
        Definition definition = definition(rule);
        throw new ConstraintConflict(definition, conflict.subject(), conflict.sources(),
            queries.conflictNames(definition, conflict.subject(), conflict.sources().keySet()));
      }
    }
  }

  /** 列表与冲突回显需要同一份已保存规则定义。 */
  Definition definition(ConstraintRule rule) {
    return new Definition(rule.name(), Relation.valueOf(rule.relation().name()), rule.type(),
        rule.memberIds(), rule.requiredIds(), rule.minimum(), rule.maximum(),
        Scope.valueOf(rule.scope().name()), rule.scopeIds());
  }

  /** 已删除或未知的类型不能静默绕过规则。 */
  private ConstraintRuleType type(String code) {
    ConstraintRuleType type = types.get(code);
    if (type == null) {
      throw BusinessException.bad("INVALID_ARGUMENT", "约束类型未注册");
    }
    return type;
  }
}
