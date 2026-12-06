package com.municipal.rbaccore.service.ddd.application.support;

import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionResult;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionSource;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.user.UserResult;
import com.municipal.rbaccore.service.port.user.UserWithRolesResult;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 将不可变领域聚合显式映射为公开契约结果，不暴露口令或手机号。 */
public final class DddResults {
  private DddResults() {}

  /** 角色状态和固定级别完整返回。 */
  public static RoleResult role(Role value) {
    RoleResult result = new RoleResult();
    result.setId(value.id());
    result.setCode(value.code());
    result.setName(value.name());
    result.setManagementLevel(value.managementLevel());
    result.setType(RoleType.valueOf(value.type().name()));
    result.setOwnerDepartmentId(
        value.ownerDepartment() == null ? null : value.ownerDepartment().id());
    result.setOwnerDepartmentName(
        value.ownerDepartment() == null ? null : value.ownerDepartment().name());
    result.setApplicationId(value.application() == null ? null : value.application().id());
    result.setApplicationName(value.application() == null ? null : value.application().name());
    result.setEnabled(value.enabled());
    return result;
  }

  /** 按角色ID稳定输出已经分配的完整摘要。 */
  public static List<RoleResult> assigned(User user) {
    return user.roles().stream()
        .sorted(Comparator.comparing(Role::id))
        .map(DddResults::role)
        .toList();
  }

  /** 人员查询包含原职位和当前状态。 */
  public static UserResult person(User user, boolean writable) {
    UserResult result = new UserResult();
    result.setId(user.id());
    result.setUsername(user.username());
    result.setName(user.name());
    result.setPosition(user.position());
    result.setDepartmentId(user.department().id());
    result.setDepartmentName(user.department().name());
    result.setEnabled(user.enabled());
    result.setWritable(writable);
    result.setRoles(assigned(user));
    return result;
  }

  /** 管理动作只返回契约明确的人员字段及已保存角色编号。 */
  public static UserWithRolesResult updated(User user) {
    UserWithRolesResult result = new UserWithRolesResult();
    result.setId(user.id());
    result.setUsername(user.username());
    result.setName(user.name());
    result.setDepartmentId(user.department().id());
    result.setEnabled(user.enabled());
    result.setRoleIds(user.roles().stream().map(Role::id).sorted().toList());
    return result;
  }

  /** 将领域有效权限并集映射为契约结果，来源角色按ID稳定排序。 */
  public static List<EffectivePermissionResult> effectivePermissions(
      Map<Permission, Set<Role>> grouped) {
    return grouped.entrySet().stream()
        .map(entry -> effectivePermission(entry.getKey(), entry.getValue()))
        .toList();
  }

  /** 关系编号、应用状态及来源角色显式补充，不依赖领域对象在HTTP序列化阶段展开。 */
  private static EffectivePermissionResult effectivePermission(
      Permission permission, Set<Role> roles) {
    EffectivePermissionResult result = new EffectivePermissionResult();
    result.setId(permission.id());
    result.setSystemId(permission.system().id());
    result.setSystemCode(permission.system().code());
    result.setSystemName(permission.system().name());
    result.setSystemEnabled(permission.system().enabled());
    result.setParentId(permission.parentId());
    result.setType(PermissionType.valueOf(permission.type().name()));
    result.setCode(permission.code());
    result.setName(permission.name());
    result.setSources(roles.stream().sorted(Comparator.comparing(Role::id)).map(DddResults::source).toList());
    return result;
  }

  /** 来源角色只保留展示与追溯需要的稳定身份和状态。 */
  private static EffectivePermissionSource source(Role role) {
    EffectivePermissionSource source = new EffectivePermissionSource();
    source.setRoleId(role.id());
    source.setRoleCode(role.code());
    source.setRoleName(role.name());
    source.setRoleEnabled(role.enabled());
    return source;
  }
}
