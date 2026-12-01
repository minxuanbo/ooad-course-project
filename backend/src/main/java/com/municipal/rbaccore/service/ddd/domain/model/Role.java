package com.municipal.rbaccore.service.ddd.domain.model;

import java.util.Map;
import java.util.Set;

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
    this(id, code, name, managementLevel, enabled, permissions, type, ownerDepartment,
        application, Map.of());
  }

  /** 独立节点策略变更携带目标部门和角色；空值删除显式记录。 */
  public record DepartmentRule(Long departmentId, Long roleId, Boolean allowed) {}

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

  /** 部门角色从空权限开始，所属组织只由管理员创建时显式指定。 */
  public static Role departmental(String code, String name, Department owner) {
    return new Role(
        null, code.trim(), name.trim(), null, true, Set.of(), Type.DEPARTMENT_CUSTOM, owner, null);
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

  /** 一次整体替换已核实的直接权限。 */
  public Role replacePermissions(Set<Permission> selected) {
    return new Role(
        id, code, name, managementLevel, enabled, selected, type, ownerDepartment, application,
        departmentRules);
  }

  /** 原规则调用只提供历史子树事实，供兼容边界使用。 */
  public boolean applicable(Set<Long> ancestors) {
    return applicable(null, ancestors);
  }

  /** 当前节点显式规则优先，历史子树只用于未经配置的既有角色。 */
  public boolean applicable(Long departmentId, Set<Long> legacyAncestors) {
    if (type != Type.DEPARTMENT_CUSTOM) return true;
    Boolean configured = departmentId == null ? null : departmentRules.get(departmentId);
    return configured != null ? configured : legacyApplies(legacyAncestors);
  }

  /** 仅由有效历史归属提供旧有资格。 */
  public boolean legacyApplies(Set<Long> ancestors) {
    return ownerDepartment != null && !ownerDepartment.deleted()
        && ancestors.contains(ownerDepartment.id());
  }
}
