package com.municipal.rbaccore.service.structured.role;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.mapping.RoleResultMapping;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleDepartmentPredicates;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.role.CreateRoleCommand;
import com.municipal.rbaccore.service.port.role.ReplaceRolePermissionsCommand;
import com.municipal.rbaccore.service.port.role.RolePageResult;
import com.municipal.rbaccore.service.port.role.RolePermissionsResult;
import com.municipal.rbaccore.service.port.role.RoleQuery;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.role.RoleUseCase;
import com.municipal.rbaccore.service.port.role.UpdateRoleCommand;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** T09角色定义和直接权限维护，复用统一授权、共同根锁及完整K保护。 */
@Service
@RequiredArgsConstructor
@Transactional
public class StructuredRoleService implements RoleUseCase {
  private final ManagedApplications applications;
  private final RoleJpaRepository roles;
  private final PermissionJpaRepository permissions;
  private final StructuredGlobalManagementAccess access;
  private final StructuredAuthenticationService auth;
  private final StructuredEffectivePermissionService effective;
  private final RequestContext requests;
  private final StructuredPersonnelAuthority authority;
  private final DepartmentJpaRepository departments;
  private final ApplicationPermissionCatalog catalog;

  /** 读取按实际 API 鉴权，角色定义继续使用可信根门禁。 */
  @Override
  public void checkTarget(String header, Long id, boolean write) {
    if (write) {
      access.require(header);
    } else {
      requireRead(header);
    }
  }

  /** 按当前请求的实际 API 检查角色读取能力。 */
  private void requireRead(String header) {
    CurrentIdentity actor = auth.require(header);
    RequestContext.Operation operation = requests.operation();
    if (operation == null) throw BusinessException.unauthorized();
    if (!effective.allows(actor.id(), operation.method(), operation.template())) {
      throw BusinessException.forbidden();
    }
  }

  /** 计数和取页共用快照，避免并发写入造成条目与总数不一致。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RolePageResult list(String header, RoleQuery query) {
    requireRead(header);
    String search = query.getQ() == null ? "" : query.getQ().toLowerCase(Locale.ROOT);
    String pattern =
        "%" + search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    Long targetDepartment = query.getAvailableToDepartmentId();
    Set<Long> ancestors =
        targetDepartment == null ? Set.of() : departments.ancestorIds(targetDepartment);
    if (targetDepartment != null && !ancestors.contains(targetDepartment)) {
      throw new BusinessException(404, "RESOURCE_NOT_FOUND", "部门不存在");
    }
    Specification<RoleEntity> filter =
        (root, criteria, builder) ->
            builder.and(
                RoleDepartmentPredicates.catalog(
                    root, criteria, builder, targetDepartment, ancestors, query.isPolicyAllowed()),
                query.getType() == null
                    ? builder.conjunction()
                    : builder.equal(root.get("type"), query.getType()),
                query.getOwnerDepartmentId() == null
                    ? builder.conjunction()
                    : builder.equal(
                        root.get("ownerDepartment").get("id"), query.getOwnerDepartmentId()),
                builder.or(
                    builder.like(builder.lower(root.get("name")), pattern, '\\'),
                    builder.like(builder.lower(root.get("code")), pattern, '\\')),
                query.getEnabled() == null
                    ? builder.conjunction()
                    : builder.equal(root.get("enabled"), query.getEnabled()));
    long total = roles.count(filter);
    if ((long) query.getPage() * query.getSize() >= total) {
      return new RolePageResult(List.of(), total, query.getPage(), query.getSize());
    }
    List<RoleResult> items =
        roles
            .findAll(filter, PageRequest.of(query.getPage(), query.getSize(), Sort.by("id")))
            .getContent()
            .stream()
            .map(this::listedRole)
            .toList();
    return new RolePageResult(items, total, query.getPage(), query.getSize());
  }

  /** 目录附带节点配置事实，供页面按当前角色维护资格展示操作。 */
  private RoleResult listedRole(RoleEntity role) {
    RoleResult result = result(role);
    result.setDepartmentAvailabilityConfigured(
        role.isCustom() && !role.getDepartmentRules().isEmpty());
    return result;
  }

  /** 返回保存真值而非有效权限投影，停用项仍可识别和移除。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RolePermissionsResult selected(String header, Long id) {
    requireRead(header);
    return selectedResult(role(id));
  }

  /** 创建空权限启用角色；编码判重与数据库唯一约束均不按角色名授权。 */
  public RoleResult create(String header, CreateRoleCommand command) {
    return write(
        header,
        actor -> {
          if (roles.existsByCode(command.getCode())) {
            throw new BusinessException(409, "DATA_CONFLICT", "角色编码已存在");
          }
          RoleEntity created = new RoleEntity(command.getCode(), command.getName());
          if (command.getType() == RoleType.DEPARTMENT_CUSTOM) {
            requireAdministratorLevel(actor);
            created.belongTo(null);
          }
          return result(roles.saveAndFlush(created));
        });
  }

  /** 更名及启停在同一事务提交，保护失败时所有字段一起回滚。 */
  public RoleResult patch(String header, Long id, UpdateRoleCommand command) {
    return write(
        header,
        actor -> {
          RoleEntity role = role(id);
          requireDefinition(actor, role);
          CloneFactory.copyNotNull(role, command);
          return result(roles.saveAndFlush(role));
        });
  }

  /** 先校验完整集合及既有系统边界，再整体替换；不静默清理外系统授权。 */
  public RolePermissionsResult replacePermissions(
      String header, Long id, ReplaceRolePermissionsCommand command) {
    return write(
        header,
        actor -> {
          RoleEntity role = role(id);
          requireDefinition(actor, role);
          Set<String> registeredSystems = applications.codes();
          if (role.getPermissions().stream()
              .anyMatch(
                  permission -> !registeredSystems.contains(permission.getSystem().getCode()))) {
            throw BusinessException.bad("INVALID_ARGUMENT", "角色包含当前范围之外的授权，请先复核所属系统");
          }
          List<PermissionEntity> selected = permissions.findAllById(command.getIds());
          if (selected.size() != command.getIds().size()
              || selected.stream()
                  .anyMatch(
                      permission ->
                          !permission.isEnabled()
                              || RbacCatalog.SYSTEM_CODE.equals(permission.getSystem().getCode())
                                  && !permission.getSystem().isEnabled()
                              || !registeredSystems.contains(permission.getSystem().getCode()))) {
            throw BusinessException.bad("INVALID_ARGUMENT", "只能保存已登记系统的启用权限");
          }
          role.replacePermissions(selected);
          roles.saveAndFlush(role);
          return selectedResult(role);
        });
  }

  /** 根门禁已在锁后校验，部门角色定义另查当前有效五级。 */
  private void requireAdministratorLevel(CurrentIdentity actor) {
    if (authority.level(actor) != 5) {
      throw BusinessException.scopeDenied();
    }
  }

  /** 已挂载定义可能影响部门委派，要求可信根有效五级。 */
  private void requireDefinition(CurrentIdentity actor, RoleEntity role) {
    if (role.getType() == RoleType.DEPARTMENT_CUSTOM
        || (role.isCustom() && !role.getDepartmentRules().isEmpty())) {
      requireAdministratorLevel(actor);
    }
  }

  /** 和T07共用同一锁，拿锁后重新鉴权；保存错误就地翻译且整个事务回滚。 */
  private <T> T write(String header, Function<CurrentIdentity, T> change) {
    try {
      return access.writeAsActor(header, change);
    } catch (DataIntegrityViolationException | ConcurrencyFailureException exception) {
      throw new BusinessException(409, "DATA_CONFLICT", "角色保存冲突，请刷新后重试");
    } catch (DataAccessException exception) {
      throw new BusinessException(500, "INTERNAL_ERROR", "角色保存失败，请重试");
    }
  }

  /** 全局范围内未知角色返回稳定404，不泄漏表和SQL细节。 */
  private RoleEntity role(Long id) {
    return roles
        .findById(id)
        .orElseThrow(() -> new BusinessException(404, "RESOURCE_NOT_FOUND", "角色不存在"));
  }

  /** 同名字段由课程CloneFactory映射，primitive状态显式转换。 */
  private RoleResult result(RoleEntity role) {
    return RoleResultMapping.result(role);
  }

  /** 固定ID顺序，不加入祖先菜单或衍生权限。 */
  private RolePermissionsResult selectedResult(RoleEntity role) {
    Map<String, Optional<String>> loginCodes = new HashMap<>();
    List<RolePermissionsResult.Item> items =
        role.getPermissions().stream()
            .sorted(Comparator.comparing(PermissionEntity::getId))
            .map(
                permission -> {
                  Optional<String> login =
                      loginCodes.computeIfAbsent(
                          permission.getSystem().getCode(), catalog::loginCodeFor);
                  return new RolePermissionsResult.Item(
                      permission.getId(),
                      permission.getSystem().getId(),
                      permission.getName(),
                      permission.getType(),
                      login.filter(permission.getCode()::equals).isPresent());
                })
            .toList();
    return new RolePermissionsResult(role.getId(), items);
  }

  /** 全局五级仅可删除没有任何引用的自定义角色。 */
  @Override
  public void deleteRole(String header, Long id) {
    write(header, actor -> {
      requireAdministratorLevel(actor);
      RoleEntity target = role(id);
      Set<PermissionEntity> granted = target.getPermissions();
      if (target.getType() == RoleType.SYSTEM_BUILTIN || target.getType() == RoleType.APPLICATION_PRESET)
        throw new BusinessException(409, "ROLE_PROTECTED", "系统内置角色和应用预置角色不能删除。");
      if (target.getOwnerDepartment() != null || !target.getDepartmentRules().isEmpty())
        throw new BusinessException(409, "ROLE_IN_USE",
            "角色仍关联部门，请先解除部门可用关系或保留原归属。");
      if (!granted.isEmpty())
        throw new BusinessException(409, "ROLE_IN_USE", "角色仍有权限，请先清空该角色的权限。");
      RoleJpaRepository.References refs = roles.references(id);
      if (refs.getHolderCount() > 0)
        throw new BusinessException(409, "ROLE_IN_USE", "员工仍持有该角色，请先撤回分配。");
      if (refs.getInheritanceCount() > 0)
        throw new BusinessException(409, "ROLE_IN_USE", "角色仍参与继承，请先解除与父角色和子角色的关系。");
      if (refs.getRuleCount() > 0)
        throw new BusinessException(409, "ROLE_IN_USE", "授权约束仍引用该角色，请先调整约束。");
      roles.delete(target);
      roles.flush();
      return null;
    });
  }
}
