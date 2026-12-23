package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.Optional;

/** 仅以锁内读取的不可变事实判断删除，不读取仓储或修改实体。 */
public final class DeletionDecision {
  private DeletionDecision() {}

  /** 不能删除的原因和建议，事务服务负责翻译成业务异常。 */
  public record Conflict(String code, String message) {}

  /** 应用的配置规模和引用，包括所有停用项。 */
  public record Registration(
      String code, long presets, long apis, long permissions, long logins,
      long grants, long rules, long mappings) {}

  /** 直接授权、所有部门委派、人员持有、父子继承和约束均按实际保存关系判断。 */
  public record Role(
      RoleType type, boolean owned, int departments, int permissions,
      long holders, long inheritance, long rules) {}

  /** 自动创建的登录资格不属于业务配置，引用仍需单独检查。 */
  public static Optional<Conflict> application(Registration app) {
    if (RbacCatalog.SYSTEM_CODE.equals(app.code()) || app.presets() > 0)
      return Optional.of(new Conflict("APPLICATION_PROTECTED", "系统内置或含预置角色的应用不能删除。"));
    if (app.grants() > 0)
      return Optional.of(new Conflict("APPLICATION_IN_USE", "角色仍持有该应用的权限，请先撤回授权。"));
    if (app.rules() > 0)
      return Optional.of(new Conflict("APPLICATION_IN_USE", "授权约束仍引用该应用的权限，请先调整约束。"));
    if (app.apis() > 0 || app.permissions() != app.logins() || app.mappings() > 0)
      return Optional.of(new Conflict("APPLICATION_IN_USE",
          "应用已有接口、业务权限或映射，不能删除。如需停止访问，请停用应用。"));
    return Optional.empty();
  }

  /** 系统内置和应用预置角色不能删除，自定义角色不能连带删除现有关系。 */
  public static Optional<Conflict> role(Role role) {
    if (role.type() == RoleType.SYSTEM_BUILTIN || role.type() == RoleType.APPLICATION_PRESET)
      return Optional.of(new Conflict("ROLE_PROTECTED", "系统内置角色和应用预置角色不能删除。"));
    if (role.owned() || role.departments() > 0)
      return Optional.of(new Conflict("ROLE_IN_USE", "角色仍关联部门，请先解除部门可用关系或保留原归属。"));
    if (role.permissions() > 0)
      return Optional.of(new Conflict("ROLE_IN_USE", "角色仍有权限，请先清空该角色的权限。"));
    if (role.holders() > 0)
      return Optional.of(new Conflict("ROLE_IN_USE", "员工仍持有该角色，请先撤回分配。"));
    if (role.inheritance() > 0)
      return Optional.of(new Conflict("ROLE_IN_USE", "角色仍参与继承，请先解除与父角色和子角色的关系。"));
    if (role.rules() > 0)
      return Optional.of(new Conflict("ROLE_IN_USE", "授权约束仍引用该角色，请先调整约束。"));
    return Optional.empty();
  }
}
