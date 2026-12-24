package com.municipal.rbaccore.service.fullpower.domain.model;

/** 领域规则失败不绑定HTTP状态或Spring异常。 */
public class DomainRuleViolation extends RuntimeException {
  /** 需要映射成既有接口错误语义的规则。 */
  public enum Rule {
    LOGIN_IDENTITY_CONFLICT,
    ROLE_NOT_ASSIGNABLE,
    APPLICATION_PROTECTED,
    APPLICATION_IN_USE,
    ROLE_PROTECTED,
    ROLE_IN_USE,
    ROLE_AVAILABILITY_IN_USE,
    DEPARTMENT_SCOPE_DENIED,
    CONSTRAINT_SCOPE_IN_USE,
    INVALID_PERMISSION,
    INVALID_ROLE_SELECTION,
    USER_ROLES_CHANGED,
    UNKNOWN_ROLE_PARENT,
    ROLE_INHERITANCE_CYCLE,
    INVALID_MAPPING,
    INVALID_TREE,
    INVALID_CHILD,
    APPLICATION_CONFIGURATION_INVALID,
    ROLE_GRANTS_WRITE_DENIED,
    RBAC_CONSTRAINT_VIOLATION,
    DEPARTMENT_ROOT_REQUIRED,
    DEPARTMENT_NOT_EMPTY,
    DEPARTMENT_NAME_CONFLICT
  }

  private final Rule rule;

  /** 保留稳定规则标识及可读原因。 */
  public DomainRuleViolation(Rule rule, String message) {
    super(message);
    this.rule = rule;
  }

  /** 应用适配层据规则选择既有对外业务错误。 */
  public Rule rule() {
    return rule;
  }
}
