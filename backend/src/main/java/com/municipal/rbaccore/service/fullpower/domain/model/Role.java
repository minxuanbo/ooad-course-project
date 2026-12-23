package com.municipal.rbaccore.service.fullpower.domain.model;

import com.municipal.rbaccore.service.fullpower.domain.collaboration.RoleCatalog;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;

/** 角色自身维护元数据、直接权限和父边，其他角色只通过目录协作。 */
@Getter
@Accessors(fluent = true)
public final class Role {
  private final Long id;
  private final String code;
  private String name;
  private final Integer managementLevel;
  private boolean enabled;
  private Set<Permission> permissions;
  private final Type type;
  private final Department ownerDepartment;
  private final ApplicationSystem application;
  private final Map<Long, Boolean> departmentRules;
  @Getter(AccessLevel.NONE)
  private Set<Long> directParentIds;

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

  /** 角色目录和授权投影只装载使用的事实，父边由专用读取入口补齐。 */
  public Role(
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
    this(id, code, name, managementLevel, enabled, permissions, type, ownerDepartment, application,
        departmentRules, null);
  }

  /** 从存储恢复独立状态，防止持久化集合成为聚合的可变成员。 */
  public Role(
      Long id,
      String code,
      String name,
      Integer managementLevel,
      boolean enabled,
      Set<Permission> permissions,
      Type type,
      Department ownerDepartment,
      ApplicationSystem application,
      Map<Long, Boolean> departmentRules,
      Set<Long> directParentIds) {
    this.id = id;
    this.code = code;
    this.name = name;
    this.managementLevel = managementLevel;
    this.enabled = enabled;
    this.permissions = Set.copyOf(permissions);
    this.type = type;
    this.ownerDepartment = ownerDepartment;
    this.application = application;
    this.departmentRules = Map.copyOf(departmentRules);
    this.directParentIds = directParentIds == null ? null : Set.copyOf(directParentIds);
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
    if (name != null) this.name = name.trim();
    if (enabled != null) this.enabled = enabled;
    return this;
  }

  /** 自身核对可信根五级资格、父集合存在性和成环，成功才替换恢复的父边。 */
  public Role inheritFrom(User actor, Department.Key trustedRoot, List<Long> requested, RoleCatalog roles) {
    if (!actor.canAdministerRoles() || !trustedRoot.value().equals(actor.department().id())) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.ROLE_NOT_ASSIGNABLE, "角色继承需要可信根当前有效五级");
    }
    requireLoadedParents();
    Set<Long> proposed = Set.copyOf(requested);
    Set<Role> candidates = roles.select(new Selection(proposed));
    Set<Long> actual = candidates.stream().map(Role::id).collect(Collectors.toUnmodifiableSet());
    if (actual.size() != requested.size() || !actual.equals(proposed)) {
      throw new DomainRuleViolation(DomainRuleViolation.Rule.UNKNOWN_ROLE_PARENT, "父角色不存在");
    }
    RoleHierarchy current = roles.hierarchy();
    if (candidates.stream().anyMatch(parent -> current.reaches(parent, id))) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.ROLE_INHERITANCE_CYCLE, "角色不能继承自身或形成循环");
    }
    directParentIds = proposed;
    return this;
  }

  /** 将聚合已接受的完整父边写入同一事务。 */
  public RoleHierarchy.ParentChange parentChange() {
    requireLoadedParents();
    return new RoleHierarchy.ParentChange(id, directParentIds);
  }

  /** 普通授权投影不携带直接父边，不能用于继承写入。 */
  private void requireLoadedParents() {
    if (directParentIds == null) {
      throw new IllegalStateException("维护继承关系须先恢复角色的直接父边");
    }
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
    permissions = Set.copyOf(selected);
    return this;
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

  /** 部门范围、级别和计划权限均来自同一个锁后快照。 */
  public record Delegation(
      int actorLevel, boolean administrator, Set<Long> allowedPermissions, Set<String> systems,
      Set<Long> manageable, Set<Long> targetAncestors, Long targetDepartment) {
    /** 构建后不能改换本次授权的范围和权限子集。 */
    public Delegation {
      allowedPermissions = Set.copyOf(allowedPermissions);
      systems = Set.copyOf(systems);
      manageable = Set.copyOf(manageable);
      targetAncestors = Set.copyOf(targetAncestors);
    }
  }

  /** 角色定义决定能否授撤，父链补全可能生效的完整权限。 */
  public boolean permitsDelegation(Delegation delegation, RoleHierarchy hierarchy) {
    boolean allowedByLevel = isCustom()
        ? delegation.administrator() || availableForDelegation(delegation)
        : managementLevel <= delegation.actorLevel();
    return allowedByLevel
        && hierarchy.withinPermissionSubset(this, delegation.allowedPermissions(), delegation.systems());
  }

  /** 自定义角色优先使用节点显式挂载，沿用历史归属时核对操作者可管理的实际节点。 */
  private boolean availableForDelegation(Delegation delegation) {
    if (delegation.actorLevel() < FIRST_MANAGER_LEVEL) return false;
    Long node = delegation.targetDepartment();
    if (node != null && departmentRules.containsKey(node)) {
      return delegation.manageable().contains(node) && Boolean.TRUE.equals(departmentRules.get(node));
    }
    return legacyApplies(delegation.targetAncestors())
        && delegation.manageable().contains(ownerDepartment.id());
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

  /** 可变的授权集合不参与实体身份。 */
  @Override
  public boolean equals(Object other) {
    return this == other || other instanceof Role role && id != null && id.equals(role.id);
  }

  /** 同一持久化 ID 的恢复对象在集合中有相同身份。 */
  @Override
  public int hashCode() {
    return id == null ? System.identityHashCode(this) : Objects.hashCode(id);
  }

  /** 角色外部的持有、继承和授权约束关系。 */
  public record References(long holders, long inheritance, long rules) {}

  /** 删除不得隐式撤销授权、部门委派、继承或约束。 */
  public void requireDeletable(java.util.function.Supplier<References> catalog) {
    if (type == Type.SYSTEM_BUILTIN || type == Type.APPLICATION_PRESET)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_PROTECTED,
          "系统内置角色和应用预置角色不能删除。");
    if (ownerDepartment != null || !departmentRules.isEmpty())
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "角色仍关联部门，请先解除部门可用关系或保留原归属。");
    if (!permissions.isEmpty())
      throw new DomainRuleViolation(DomainRuleViolation.Rule.ROLE_IN_USE,
          "角色仍有权限，请先清空该角色的权限。");
    References current = catalog.get();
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
