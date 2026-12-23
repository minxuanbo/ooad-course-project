package com.municipal.rbaccore.service.fullpower.domain.model;

/** 授权关联归属的系统与它当前的启用状态。 */
public record ApplicationSystem(
    Long id, String code, String name, boolean enabled) {
  public static final String CODE_RBAC = "rbac";

  /** 应用与配置共用一个系统标识。 */
  public record Key(Long systemId) {}

  /** 判断是否为RBAC管理受众，不限制数据库登记的其他应用目录。 */
  public boolean isRbac() {
    return CODE_RBAC.equals(code);
  }

  /** 应用资料和可用性保持同一身份；空字段不覆盖既有事实。 */
  public ApplicationSystem revise(String changedName, Boolean available) {
    return new ApplicationSystem(
        id,
        code,
        changedName == null ? name : changedName.trim(),
        available == null ? enabled : available);
  }

  /** 登记资料和关联关系包含所有停用记录。 */
  public record Registration(
      long presets, long apis, long permissions, long logins, long grants, long rules, long mappings) {}

  /** 只有新建后尚未开展授权和配置的应用可以连同登录项一起删除。 */
  public void requireDeletable(java.util.function.Supplier<Registration> catalog) {
    Registration current = catalog.get();
    if (isRbac() || current.presets() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.APPLICATION_PROTECTED,
          "系统内置或含预置角色的应用不能删除。");
    if (current.grants() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.APPLICATION_IN_USE,
          "角色仍持有该应用的权限，请先撤回授权。");
    if (current.rules() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.APPLICATION_IN_USE,
          "授权约束仍引用该应用的权限，请先调整约束。");
    if (current.apis() > 0 || current.permissions() != current.logins() || current.mappings() > 0)
      throw new DomainRuleViolation(DomainRuleViolation.Rule.APPLICATION_IN_USE,
          "应用已有接口、业务权限或映射，不能删除。如需停止访问，请停用应用。");
  }
}
