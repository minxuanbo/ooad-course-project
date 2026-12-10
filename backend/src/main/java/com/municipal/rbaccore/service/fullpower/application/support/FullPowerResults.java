package com.municipal.rbaccore.service.fullpower.application.support;

import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.Permission;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.AuthorizationPolicy;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionResult;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionSource;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.user.UserResult;
import com.municipal.rbaccore.service.port.user.UserWithRolesResult;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** 将不可变领域聚合显式映射为公开契约结果，不暴露口令或手机号。 */
public final class FullPowerResults {
  private FullPowerResults() {}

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
        .map(FullPowerResults::role)
        .toList();
  }

  /** 人员目录保留原职位、电话号码和当前状态。 */
  public static UserResult person(User user, boolean writable) {
    UserResult result = new UserResult();
    result.setId(user.id());
    result.setUsername(user.username());
    result.setName(user.name());
    result.setPosition(user.position());
    result.setPhone(user.phone());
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

  /** 映射领域产生的有效权限，并独立展示已授角色与关联应用。 */
  public static EffectivePermissionsResult permissionOverview(
      AuthorizationFacts facts, Set<String> registered, ApiOperationCatalog operations, boolean global) {
    Map<String, String> loginCodes = new HashMap<>();
    List<EffectivePermissionResult> permissions =
        AuthorizationPolicy.permissionsWithSources(facts, registered).entrySet().stream()
            .map(
                entry -> {
                  Permission permission = entry.getKey();
                  String loginCode =
                      loginCodes.computeIfAbsent(
                          permission.system().code(),
                          code -> operations.loginCodeFor(code).orElse(""));
                  return effectivePermission(permission, entry.getValue(), loginCode, global);
                })
            .toList();
    List<Role> roles =
        facts.user().roles().stream().sorted(Comparator.comparing(Role::id)).toList();
    List<SystemResult> systems =
        roles.stream()
            .flatMap(role -> Stream.concat(Stream.of(role), facts.hierarchy().ancestors(role)))
            .flatMap(role -> role.permissions().stream())
            .map(Permission::system)
            .filter(system -> registered.contains(system.code()))
            .distinct()
            .sorted(Comparator.comparing(ApplicationSystem::id))
            .map(FullPowerResults::permissionSystem)
            .toList();
    return new EffectivePermissionsResult(
        permissions, roles.stream().map(FullPowerResults::source).toList(), systems);
  }

  /** 关系编号、类型转换与配置的登录资格来自领域事实。 */
  private static EffectivePermissionResult effectivePermission(
      Permission permission, Set<AuthorizationPolicy.Grant> grants, String loginCode, boolean global) {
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
    result.setLogin(permission.code().equals(loginCode));
    if (permission.system().isRbac()) {
      result.setNavigationMenu(
          RbacCatalog.navigationMenuForRead(permission.code(),
              route -> permission.apis().stream().anyMatch(
                  api -> api.enabled()
                      && route.method().equals(api.route().method())
                      && route.path().equals(api.route().path())),
              global));
    }
    result.setSources(
        grants.stream()
            .sorted(
                Comparator.comparing((AuthorizationPolicy.Grant grant) -> grant.assigned().id())
                    .thenComparing(grant -> grant.source().id()))
            .map(grant -> source(grant.source(), grant.assigned()))
            .toList());
    return result;
  }

  /** 应用状态与权限并集分别组装，停用应用仍可展示。 */
  private static SystemResult permissionSystem(ApplicationSystem system) {
    SystemResult result = new SystemResult();
    result.setId(system.id());
    result.setCode(system.code());
    result.setName(system.name());
    result.setEnabled(system.enabled());
    result.setConnectionStatus(ConnectionStatus.valueOf(system.connectionStatus().name()));
    return result;
  }

  /** 来源角色只保留展示与追溯需要的稳定身份和状态。 */
  private static EffectivePermissionSource source(Role role) {
    return source(role, role);
  }

  /** 区分直接获得权限和由某个持有角色间接获得权限。 */
  private static EffectivePermissionSource source(Role role, Role assigned) {
    EffectivePermissionSource source = new EffectivePermissionSource();
    source.setRoleId(role.id());
    source.setRoleCode(role.code());
    source.setRoleName(role.name());
    source.setRoleEnabled(role.enabled());
    source.setAssignedRoleId(assigned.id());
    source.setAssignedRoleName(assigned.name());
    source.setInherited(!role.id().equals(assigned.id()));
    return source;
  }
}
