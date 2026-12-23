package com.municipal.rbaccore.service.fullpower.application.role;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerRequestAccess;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerResults;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerWrite;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.PermissionRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.RoleRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.role.*;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 全局角色用例负责门禁、事务、领域行为及公开结果。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FullPowerRoleService implements RoleUseCase {
  private final ManagedApplications applications;
  private final RoleRepository roles;
  private final PermissionRepository permissions;
  private final ManagementAccessUseCase access;
  private final FullPowerWrite writes;
  private final FullPowerRequestAccess requests;
  private final UserRepository users;
  private final OrganizationRepository organizations;
  private final ApplicationPermissionCatalog catalog;

  /** 读取按实际 API 鉴权，角色定义继续使用可信根门禁。 */
  @Override
  public void checkTarget(String header, Long id, boolean write) {
    if (write) {
      access.require(header);
    } else {
      requests.require(header);
    }
  }

  /** 根门禁已在锁后校验，涉及部门委派的角色定义另查当前有效五级。 */
  private void requireAdministratorLevel(CurrentIdentity actor) {
    if (users.find(new User.Key(actor.id())).orElseThrow(BusinessException::unauthorized).level()
        != Role.ADMIN_LEVEL) {
      throw BusinessException.scopeDenied();
    }
  }

  /** 已挂载共享定义和历史部门定义遵守同一维护级别。 */
  private void requireDefinition(CurrentIdentity actor, Role role) {
    if (role.type() == Role.Type.DEPARTMENT_CUSTOM
        || (role.isCustom() && !role.departmentRules().isEmpty())) {
      requireAdministratorLevel(actor);
    }
  }

  /** 在同一数据库快照查询角色条目及总数。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RolePageResult list(String header, RoleQuery query) {
    requests.require(header);
    Long targetDepartment = query.getAvailableToDepartmentId();
    Set<Long> ancestors =
        targetDepartment == null
            ? Set.of()
            : OrganizationPolicy.ancestors(organizations.load(), targetDepartment);
    if (targetDepartment != null && !ancestors.contains(targetDepartment)) {
      throw new BusinessException(404, "RESOURCE_NOT_FOUND", "部门不存在");
    }
    DomainPage<Role> page =
        roles.search(
            new SearchCriteria.Roles(
                query.getQ(),
                query.getEnabled(),
                query.getPage(),
                query.getSize(),
                query.getType() == null ? null : Role.Type.valueOf(query.getType().name()),
                query.getOwnerDepartmentId(),
                targetDepartment,
                ancestors,
                query.isPolicyAllowed()));
    return new RolePageResult(
        page.items().stream().map(this::listedRole).toList(),
        page.total(),
        page.page(),
        page.size());
  }

  /** 目录附带节点配置事实，供页面按当前角色维护资格展示操作。 */
  private RoleResult listedRole(Role role) {
    RoleResult result = FullPowerResults.role(role);
    result.setDepartmentAvailabilityConfigured(role.isCustom() && !role.departmentRules().isEmpty());
    return result;
  }

  /** 读回已选的显式权限，停用项目也可用于识别与撤销。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RolePermissionsResult selected(String header, Long id) {
    requests.require(header);
    return selection(role(id));
  }

  /** 自定义角色从空权限开始，编码唯一由数据库兜底。 */
  @Override
  public RoleResult create(String header, CreateRoleCommand command) {
    return writes.globalAsActor(
        header,
        actor -> {
          Role created;
          if (command.getType() == RoleType.DEPARTMENT_CUSTOM) {
            requireAdministratorLevel(actor);
            created = Role.departmental(command.getCode(), command.getName());
          } else created = Role.custom(command.getCode(), command.getName(), null);
          return FullPowerResults.role(roles.save(created));
        });
  }

  /** 更名及启停不修改固定级别或现有权限集合。 */
  @Override
  public RoleResult patch(String header, Long id, UpdateRoleCommand command) {
    return writes.globalAsActor(
        header,
        actor -> {
          Role current = role(id);
          requireDefinition(actor, current);
          return FullPowerResults.role(
              roles.save(current.revise(command.getName(), command.getEnabled())));
        });
  }

  /** 应用明确解析所选权限，领域整体校验、替换直接集合。 */
  @Override
  public RolePermissionsResult replacePermissions(
      String header, Long id, ReplaceRolePermissionsCommand command) {
    return writes.globalAsActor(
        header,
        actor -> {
          Role role = role(id);
          requireDefinition(actor, role);
          Permission.Selection requested = new Permission.Selection(command.getIds());
          Set<Permission> selected = permissions.select(requested);
          return selection(
              roles.save(role.replacePermissions(selected, requested, applications.codes())));
        });
  }

  /** 门禁通过后，未知角色按资源不存在返回。 */
  private Role role(Long id) {
    return roles
        .find(new Role.Key(id))
        .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
  }

  /** 按稳定顺序返回持久化的完整编号。 */
  private RolePermissionsResult selection(Role role) {
    Map<String, Optional<String>> loginCodes = new HashMap<>();
    List<RolePermissionsResult.Item> items =
        role.permissions().stream()
            .sorted(Comparator.comparing(Permission::id))
            .map(
                permission -> {
                  Optional<String> login =
                      loginCodes.computeIfAbsent(
                          permission.system().code(), catalog::loginCodeFor);
                  return new RolePermissionsResult.Item(
                      permission.id(),
                      permission.system().id(),
                      permission.name(),
                      PermissionType.valueOf(permission.type().name()),
                      login.filter(permission.code()::equals).isPresent());
                })
            .toList();
    return new RolePermissionsResult(role.id(), items);
  }

  /** 持有根锁后重新核实五级资格，由角色校验所有关系。 */
  @Override
  public void deleteRole(String header, Long id) {
    writes.globalAsActor(header, actor -> {
      requireAdministratorLevel(actor);
      Role target = role(id);
      target.requireDeletable(() -> roles.references(target));
      roles.delete(target);
      return null;
    });
  }
}
