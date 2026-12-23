package com.municipal.rbaccore.service.ddd.domain.model;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 共享角色聚合，直接权限集合保留停用项及外系统事实供授予保护判断。 */
public record Role(
    Long id,
    String code,
    String name,
    Integer managementLevel,
    boolean enabled,
    Set<Permission> permissions,
    Type type,
    Department ownerDepartment,
    ApplicationSystem application,
    Map<Long, Boolean> departmentRules) {
  public static final int DEFAULT_LEVEL = 1;
  public static final int PROJECT_MANAGER_LEVEL = 2;
  public static final int DEPARTMENT_MANAGER_LEVEL = 3;
  public static final int COMPANY_LEADER_LEVEL = 4;
  public static final int FIRST_MANAGER_LEVEL = PROJECT_MANAGER_LEVEL;
  public static final int ADMIN_LEVEL = 5;

  /** 来源分类不参与管理级别推断，部门角色明确限定适用组织。 */
  public enum Type {
    SYSTEM_BUILTIN,
    APPLICATION_PRESET,
    DEPARTMENT_CUSTOM,
    GLOBAL_CUSTOM
  }

  /** 原有构造入口只依据显式固定级别表达基础角色，不能按名称猜测类型。 */
  public Role(
      Long id,
      String code,
      String name,
      Integer managementLevel,
      boolean enabled,
      Set<Permission> permissions) {
    this(
        id,
        code,
        name,
        managementLevel,
        enabled,
        permissions,
        managementLevel == null ? Type.GLOBAL_CUSTOM : Type.SYSTEM_BUILTIN,
        null,
        null);
  }

  /** 历史角色及仅需元数据的投影可从空节点配置构造。 */
  public Role(
      Long id,
      String code,
      String name,
      Integer managementLevel,
      boolean enabled,
      Set<Permission> permissions,
      Type type,
      Department ownerDepartment,
      ApplicationSystem application) {
    this(
        id,
        code,
        name,
        managementLevel,
        enabled,
        permissions,
        type,
        ownerDepartment,
        application,
        Map.of());
  }

  /** 独立节点策略变更携带目标部门和角色；空值删除显式记录。 */
  public record DepartmentRule(Long departmentId, Long roleId, Boolean allowed) {}

  /** 一次节点配置决策；变更适用结果时需要确认目标部门没有持有人。 */
  public record DepartmentAvailability(DepartmentRule rule, boolean changesApplicability) {
    /** 保留已授角色，先撤回后才能改变部门可用性。 */
    public DepartmentRule confirm(boolean assigned) {
      if (changesApplicability && assigned) {
        throw new DomainRuleViolation(
            DomainRuleViolation.Rule.ROLE_AVAILABILITY_IN_USE, "请先撤回该部门员工依赖该角色的直接分配或继承关系");
      }
      return rule;
    }
  }

  /** 明确的角色查找键。 */
  public record Key(Long value) {}

  /** 批量解析请求选择的角色。 */
  public record Selection(Set<Long> ids) {}

  /** 批量编辑的权限集合不能从构造者处变更。 */
  public Role {
    permissions = Set.copyOf(permissions);
    departmentRules = Map.copyOf(departmentRules);
  }

  /** 自定义角色总是以空权限开始，无固定管理等级。 */
  public static Role custom(String code, String name, Boolean enabled) {
    return new Role(null, code.trim(), name.trim(), null, !Boolean.FALSE.equals(enabled), Set.of());
  }

  /** 共享定义从空权限开始，可用范围由任职节点另行设置。 */
  public static Role departmental(String code, String name) {
    return new Role(
        null, code.trim(), name.trim(), null, true, Set.of(), Type.DEPARTMENT_CUSTOM, null, null);
  }

  /** 修改可变元数据，身份、编码及固定级别沿用原值。 */
  public Role revise(String name, Boolean enabled) {
    return new Role(
        id,
        code,
        name == null ? this.name : name.trim(),
        managementLevel,
        enabled == null ? this.enabled : enabled,
        permissions,
        type,
        ownerDepartment,
        application,
        departmentRules);
  }

  /** 只用完整的已登记目录选权，保留对未知应用旧授权的整体保护。 */
  public Role replacePermissions(
      Set<Permission> selected, Permission.Selection requested, Set<String> registeredSystems) {
    if (permissions.stream()
        .anyMatch(permission -> !registeredSystems.contains(permission.system().code()))) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.INVALID_PERMISSION, "角色包含当前范围之外的授权，请先复核所属系统");
    }
    Set<Long> resolvedIds = selected.stream().map(Permission::id).collect(Collectors.toSet());
    if (resolvedIds.size() != selected.size()
        || resolvedIds.size() != requested.ids().size()
        || !resolvedIds.equals(Set.copyOf(requested.ids()))
        || selected.stream().anyMatch(permission -> !permission.selectableIn(registeredSystems))) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_PERMISSION, "只能保存已登记系统的启用权限");
    }
    return new Role(
        id,
        code,
        name,
        managementLevel,
        enabled,
        selected,
        type,
        ownerDepartment,
        application,
        departmentRules);
  }

  /** 根据现行可用性和历史来源决定显式覆盖或移除已无意义的规则。 */
  public DepartmentAvailability changeDepartmentAvailability(
      Long departmentId, Set<Long> ancestors, boolean allowed) {
    if (!isCustom()) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.INVALID_PERMISSION, "系统内置角色不能设为部门可用");
    }
    Boolean explicit = allowed || legacyApplies(ancestors) ? allowed : null;
    return new DepartmentAvailability(
        new DepartmentRule(departmentId, id, explicit),
        departmentAvailable(departmentId, ancestors) != allowed
            && (!allowed || type == Type.DEPARTMENT_CUSTOM));
  }

  /** 当前节点显式规则优先，历史子树只用于未经配置的既有角色。 */
  public boolean applicable(Long departmentId, Set<Long> legacyAncestors) {
    return type != Type.DEPARTMENT_CUSTOM || departmentAvailable(departmentId, legacyAncestors);
  }

  /** 无固定管理级别的角色统一按自定义角色参与部门委派。 */
  public boolean isCustom() {
    return managementLevel == null;
  }

  /** 节点是否已开放委派，旧角色可按历史归属兼容。 */
  private boolean departmentAvailable(Long departmentId, Set<Long> legacyAncestors) {
    Boolean configured = departmentId == null ? null : departmentRules.get(departmentId);
    return configured != null ? configured : legacyApplies(legacyAncestors);
  }

  /** 仅由有效历史归属提供旧有资格。 */
  public boolean legacyApplies(Set<Long> ancestors) {
    return ownerDepartment != null
        && !ownerDepartment.deleted()
        && ancestors.contains(ownerDepartment.id());
  }

  /** 角色外部的持有、继承和授权约束关系。 */
  public record References(long holders, long inheritance, long rules) {}

  /** 删除不得隐式撤销授权、部门委派、继承或约束。 */
  public void requireDeletable(References current) {
    if (type == Type.SYSTEM_BUILTIN || type == Type.APPLICATION_PRESET)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_PROTECTED,
          "系统内置角色和应用预置角色不能删除。");
    if (ownerDepartment != null || !departmentRules.isEmpty())
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "角色仍关联部门，请先解除部门可用关系或保留原归属。");
    if (!permissions.isEmpty())
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "角色仍有权限，请先清空该角色的权限。");
    if (current.holders() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "员工仍持有该角色，请先撤回分配。");
    if (current.inheritance() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "角色仍参与继承，请先解除与父角色和子角色的关系。");
    if (current.rules() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "授权约束仍引用该角色，请先调整约束。");
  }
}
