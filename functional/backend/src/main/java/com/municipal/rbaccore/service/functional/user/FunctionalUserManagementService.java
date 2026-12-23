package com.municipal.rbaccore.service.functional.user;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.mapping.RoleResultMapping;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleDepartmentPredicates;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.core.PermissionAssignments;
import com.municipal.rbaccore.service.functional.core.ProfileChanges;
import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import com.municipal.rbaccore.service.functional.core.RoleAssignments.Action;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleGraph;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import com.municipal.rbaccore.service.functional.security.FunctionalWriteService;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.role.RoleType;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.port.security.PasswordHashing;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.AssignableRolePageResult;
import com.municipal.rbaccore.service.port.user.AssignableRoleQuery;
import com.municipal.rbaccore.service.port.user.CreateUserCommand;
import com.municipal.rbaccore.service.port.user.ReplaceUserRolesCommand;
import com.municipal.rbaccore.service.port.user.TransferUserCommand;
import com.municipal.rbaccore.service.port.user.UpdateProfileCommand;
import com.municipal.rbaccore.service.port.user.UserManagementUseCase;
import com.municipal.rbaccore.service.port.user.UserRolesResult;
import com.municipal.rbaccore.service.port.user.UserWithRolesResult;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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

/** 人员在部门范围内的角色分配、停用与调动，复用共同根锁及完整K保护。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalUserManagementService implements UserManagementUseCase {
  private final ManagedApplications applications;
  private final FunctionalAuthenticationService auth;
  private final RequestContext requestContext;
  private final FunctionalEffectivePermissionService permissions;
  private final FunctionalDepartmentScopeService scope;
  private final FunctionalWriteService writes;
  private final UserJpaRepository users;
  private final FunctionalPersonnelAuthority authority;
  private final RoleJpaRepository roles;
  private final DepartmentJpaRepository departments;
  private final PasswordHashing encoder;

  /** 新增员工在根锁后校验实际写资格、目标部门范围与登录标识唯一性，口令只保存哈希。 */
  public UserWithRolesResult create(String header, CreateUserCommand command) {
    return write(
        header,
        actor -> {
          Long departmentId = command.getDepartmentId();
          requireInScope(actor, departmentId);
          DepartmentEntity department =
              departments
                  .findById(departmentId)
                  .filter(node -> !node.isDeleted())
                  .orElseThrow(BusinessException::scopeDenied);
          checkUnique(command);
          UserEntity user =
              new UserEntity(
                  command.getUsername(),
                  encoder.encode(command.getPassword()),
                  command.getName(),
                  department,
                  true);
          user.updateProfile(command.getPhone(), command.getPosition());
          users.saveAndFlush(user);
          return withRoles(user);
        });
  }

  /** 工号与手机号跨用户不碰撞，任一字段被占用即拒绝，不能取第一条或部分写入。 */
  private void checkUnique(CreateUserCommand command) {
    for (ProfileChanges.Identifier identifier :
        ProfileChanges.identifiers(command.getUsername(), command.getPhone())) {
      if (!users.findByUsernameOrPhone(identifier.value(), identifier.value()).isEmpty()) {
        throw new BusinessException(409, "DATA_CONFLICT", identifier.field() + "已被占用");
      }
    }
  }

  /** 当前角色读取保留全部已保存元数据，含停用或现已不可分配项。 */
  public UserRolesResult roles(String header, Long id) {
    CurrentIdentity actor = auth.require(header);
    return rolesView(actor, readableUser(id));
  }

  /** 候选只包含启用角色，且其有效权限ID集合为本人有效权限ID集合的子集。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public AssignableRolePageResult assignableRoles(
      String header, Long id, AssignableRoleQuery query) {
    CurrentIdentity actor = auth.require(header);
    FunctionalPersonnelAuthority.AuthoritySnapshot operator = authority.snapshot(actor);
    UserEntity target = target(actor, id);
    if (!authority.canManage(operator, target)) throw BusinessException.scopeDenied();
    Long departmentId = target.getDepartment().getId();
    String search = query.getQ() == null ? "" : query.getQ().toLowerCase(Locale.ROOT);
    roles.verifyCandidatePermissions();
    Specification<RoleEntity> filter =
        assignableFilter(
            ownPermissionIds(actor),
            operator,
            search,
            Set.copyOf(scope.allowedIds(actor)),
            departments.ancestorIds(departmentId),
            departmentId);
    long total = roles.count(filter);
    long offset = (long) query.getPage() * query.getSize();
    if (offset >= total) {
      return new AssignableRolePageResult(List.of(), total, query.getPage(), query.getSize());
    }
    List<RoleResult> items =
        roles
            .findAll(filter, PageRequest.of(query.getPage(), query.getSize(), Sort.by("id")))
            .getContent()
            .stream()
            .map(this::roleResult)
            .toList();
    return new AssignableRolePageResult(items, total, query.getPage(), query.getSize());
  }

  /** 整组校验后在同一写事务内整体替换，失败回滚全部关联。 */
  public UserWithRolesResult replaceRoles(String header, Long id, ReplaceUserRolesCommand command) {
    return write(
        header,
        actor -> {
          UserEntity target = target(actor, id);
          FunctionalPersonnelAuthority.AuthoritySnapshot operator = authority.snapshot(actor);
          if (!authority.canManage(operator, target)) throw BusinessException.scopeDenied();
          Set<Long> existingIds =
              target.getRoles().stream()
                  .map(RoleEntity::getId)
                  .collect(Collectors.toUnmodifiableSet());
          List<Long> expectedIds = command.getExpectedIds();
          if (RoleAssignments.stale(existingIds, expectedIds == null ? null : Set.copyOf(expectedIds))) {
            throw new BusinessException(409, "USER_ROLES_CHANGED", "角色已被其他操作修改，请重新读取后再保存");
          }
          Set<Long> wanted = new LinkedHashSet<>(command.getIds());
          List<RoleEntity> selected = roles.findAllById(wanted);
          if (selected.size() != wanted.size()) {
            throw BusinessException.bad("INVALID_ARGUMENT", "存在未知的角色ID");
          }
          Set<Long> ownIds = ownPermissionIds(actor);
          Set<Long> owners = Set.copyOf(scope.allowedIds(actor));
          Long departmentId = target.getDepartment().getId();
          Set<Long> ancestors = departments.ancestorIds(departmentId);
          Set<String> systems = applications.codes();
          RoleAssignments.Delegation delegation = new RoleAssignments.Delegation(
              operator.level(), operator.administrator(), departmentId, owners, ancestors, ownIds, systems);
          Stream<RoleEntity> additions = selected.stream()
              .filter(role -> !existingIds.contains(role.getId()));
          Stream<RoleEntity> removals = target.getRoles().stream()
              .filter(role -> !wanted.contains(role.getId()));
          Map<Long, RoleAssignments.Role> facts = Stream.concat(additions, removals)
              .collect(Collectors.toUnmodifiableMap(RoleEntity::getId,
                  role -> roleFacts(role, delegation,
                      wanted.contains(role.getId()) ? Action.ASSIGN : Action.REVOKE)));
          RoleAssignments.Plan plan = RoleAssignments.decide(
              new RoleAssignments.Proposal(existingIds, wanted, delegation, facts));
          if (plan.rejection().isPresent()) {
            throw BusinessException.scopeDenied();
          }
          List.copyOf(target.getRoles()).stream().filter(role -> plan.removed().contains(role.getId()))
              .forEach(target::removeRole);
          selected.stream().filter(role -> plan.added().contains(role.getId())).forEach(target::assignRole);
          users.save(target);
          return withRoles(target);
        });
  }

  /** 锁后重验目标，再核对新手机号与所有登录标识的冲突。 */
  @Override
  public void updateProfile(String header, Long id, UpdateProfileCommand command) {
    write(
        header,
        actor -> {
          UserEntity target = target(actor, id);
          authority.requireManage(actor, target);
          String phone = command.phone();
          List<Long> matches = phone == null
              ? List.of()
              : users.findByUsernameOrPhone(phone, phone).stream().map(UserEntity::getId).toList();
          if (!ProfileChanges.phoneAvailable(id, matches)) {
            throw new BusinessException(409, "DATA_CONFLICT", "手机号已被其他账号占用");
          }
          target.reviseProfile(command.name(), phone, command.position());
          return users.saveAndFlush(target);
        });
  }

  /** 停用立即生效，保留部门及角色关系；本票不提供人员恢复。 */
  public UserWithRolesResult disable(String header, Long id) {
    return write(
        header,
        actor -> {
          UserEntity target = target(actor, id);
          authority.requireManage(actor, target);
          target.setEnabled(false);
          users.save(target);
          return withRoles(target);
        });
  }

  /** 参数解析前只做最新身份、具体API、目标范围及适用的人员保护，写事务仍锁后重验。 */
  public void checkTarget(String header, Long id, boolean protectSelf) {
    CurrentIdentity actor = reauthenticate(header);
    if (id == null) return;
    if (protectSelf) authority.requireManage(actor, target(actor, id));
  }

  /** 原部门与目标部门都必须在本部门及下级范围，失败保留原归属与授权。 */
  public UserWithRolesResult move(String header, Long id, TransferUserCommand command) {
    return write(
        header,
        actor -> {
          UserEntity target = target(actor, id);
          authority.requireManage(actor, target);
          Long departmentId = command.getDepartmentId();
          requireInScope(actor, departmentId);
          DepartmentEntity department =
              departments.findById(departmentId).orElseThrow(BusinessException::scopeDenied);
          Long sourceId = target.getDepartment().getId();
          Set<Long> sourceAncestors = departments.ancestorIds(sourceId);
          Set<Long> ancestors = departments.ancestorIds(departmentId);
          List<RoleEntity> assigned = List.copyOf(target.getRoles());
          Map<Long, RoleAccess.Scope> scopes = assigned.stream()
              .collect(Collectors.toUnmodifiableMap(RoleEntity::getId,
                  role -> FunctionalEffectivePermissionService.assignmentScope(role, sourceId, departmentId)));
          Set<Long> withdrawn = RoleAccess.withdrawals(scopes, sourceId, sourceAncestors, departmentId, ancestors);
          assigned.stream().filter(role -> withdrawn.contains(role.getId())).forEach(target::removeRole);
          target.moveTo(department);
          users.save(target);
          return withRoles(target);
        });
  }

  /** 与T07/T09共用同一根锁：加锁后重新鉴权、校验并修改，最后检查完整K。 */
  <T> T write(String header, Function<CurrentIdentity, T> change) {
    try {
      return writes.write(() -> reauthenticate(header), change);
    } catch (DataIntegrityViolationException | ConcurrencyFailureException exception) {
      throw new BusinessException(409, "DATA_CONFLICT", "人员保存冲突，请刷新后重试");
    } catch (DataAccessException exception) {
      throw new BusinessException(500, "INTERNAL_ERROR", "人员保存失败，请重试");
    }
  }

  /** 拿锁后按Spring服务端方法与模板重新鉴权，不能沿用加锁前的授权结论。 */
  CurrentIdentity reauthenticate(String header) {
    CurrentIdentity actor = auth.require(header);
    RequestContext.Operation operation = requestContext.operation();
    if (operation == null) throw BusinessException.unauthorized();
    String template = operation.template();
    if (!permissions.allows(actor.id(), operation.method(), template)) {
      throw BusinessException.forbidden();
    }
    return actor;
  }

  /** 范围外对象不暴露是否存在；已获共同根范围者请求未知目标返回404。 */
  private void requireInScope(CurrentIdentity actor, Long departmentId) {
    if (scope.allowedIds(actor).contains(departmentId)) return;
    if (scope.isGlobal(actor) && !departments.existsById(departmentId)) {
      throw new BusinessException(404, "RESOURCE_NOT_FOUND", "部门不存在");
    }
    throw BusinessException.scopeDenied();
  }

  /** 已获详情读取能力时可查询全组织人员，未知目标返回404。 */
  private UserEntity readableUser(Long id) {
    return users.findById(id).orElseThrow(
        () -> new BusinessException(404, "RESOURCE_NOT_FOUND", "人员不存在"));
  }

  /** 写操作先定位目标部门，未知人员对非共同根范围统一范围拒绝。 */
  private UserEntity target(CurrentIdentity actor, Long id) {
    UserEntity user =
        users
            .findById(id)
            .orElseThrow(
                () -> {
                  if (scope.isGlobal(actor)) {
                    return new BusinessException(404, "RESOURCE_NOT_FOUND", "人员不存在");
                  }
                  return BusinessException.scopeDenied();
                });
    requireInScope(actor, user.getDepartment().getId());
    return user;
  }

  /** 权限身份而不是API路径才是角色授权子集；同API可被不同权限复用。 */
  private Set<Long> ownPermissionIds(CurrentIdentity actor) {
    return permissions.assignablePermissions(actor.id()).stream()
        .map(PermissionEntity::getId)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 数据库排除任何超出本人有效权限的角色，外系统权限不因过滤而变成空集。 */
  private Specification<RoleEntity> assignableFilter(
      Set<Long> ownIds,
      FunctionalPersonnelAuthority.AuthoritySnapshot operator,
      String search,
      Set<Long> manageableOwners,
      Set<Long> targetAncestors,
      Long departmentId) {
    Set<Long> legacyOwners = targetAncestors.stream()
        .filter(id -> operator.administrator() || manageableOwners.contains(id))
        .collect(Collectors.toUnmodifiableSet());
    String pattern =
        "%" + search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    Set<String> systems = applications.codes();
    Set<Long> unsafeHierarchy =
        FunctionalRoleGraph.excludedCandidates(
            roles.inheritanceRoots(), role -> withinDirectSubset(role, ownIds, systems));
    return (root, query, builder) -> {
      Subquery<Long> forbidden = query.subquery(Long.class);
      Root<RoleEntity> candidate = forbidden.correlate(root);
      Join<RoleEntity, PermissionEntity> permission = candidate.join("permissions");
      Predicate outside =
          ownIds.isEmpty() ? builder.conjunction() : builder.not(permission.get("id").in(ownIds));
      forbidden
          .select(permission.get("id"))
          .where(
              builder.or(
                  builder.not(permission.get("system").get("code").in(systems)),
                  builder.and(
                      builder.isTrue(permission.get("enabled")),
                      builder.or(
                          builder.isTrue(permission.get("system").get("enabled")),
                          builder.notEqual(
                              permission.get("system").get("code"), RbacCatalog.SYSTEM_CODE)),
                      outside)));
      Predicate departmentRole = builder.equal(root.get("type"), RoleType.DEPARTMENT_CUSTOM);
      Predicate departmentAllowed =
          RoleDepartmentPredicates.allowed(root, query, builder, departmentId, legacyOwners);
      return builder.and(
          builder.isTrue(root.get("enabled")),
          operator.administrator()
              ? builder.or(
                  builder.isNull(root.get("managementLevel")),
                  builder.le(root.get("managementLevel"), operator.level()))
              : builder.or(
                  builder.le(root.get("managementLevel"), operator.level()),
                  builder.and(RoleDepartmentPredicates.custom(root, builder), departmentAllowed)),
          builder.or(builder.not(departmentRole), departmentAllowed),
          builder.not(builder.exists(forbidden)),
          unsafeHierarchy.isEmpty()
              ? builder.conjunction()
              : builder.not(root.get("id").in(unsafeHierarchy)),
          builder.or(
              builder.like(builder.lower(root.get("name")), pattern, '\\'),
              builder.like(builder.lower(root.get("code")), pattern, '\\')));
    };
  }

  /** 角色元数据按ID升序输出，状态显式转换不依赖primitive映射。 */
  private RoleResult roleResult(RoleEntity role) {
    return RoleResultMapping.result(role);
  }

  /** 按同一操作方向收集事实并判断当前项是否应在界面中锁定。 */
  private boolean blocked(RoleEntity role, RoleAssignments.Delegation delegation, Action action) {
    return RoleAssignments.failure(delegation, roleFacts(role, delegation, action), action).isPresent();
  }

  /** 只有可能通过部门委派的变化项才读取父链，核心仅收到不可变值。 */
  private RoleAssignments.Role roleFacts(
      RoleEntity role, RoleAssignments.Delegation delegation, Action action) {
    Integer level = role.getManagementLevel();
    RoleAccess.Scope scope = RoleAssignments.needsScope(
        delegation, level, role.getType(), role.isEnabled(), action)
        ? FunctionalEffectivePermissionService.roleScope(role, delegation.department())
        : new RoleAccess.Scope(role.isEnabled(), role.getType() == RoleType.DEPARTMENT_CUSTOM, null, Map.of());
    Set<PermissionAssignments.Permission> grants =
        RoleAssignments.delegationFailure(delegation, level, role.isCustom(), scope, action).isEmpty()
            ? plannedPermissions(role, delegation.ownPermissions(), delegation.applications()) : Set.of();
    return new RoleAssignments.Role(level, role.isCustom(), scope, grants);
  }

  /** 成功时收集全部启用父链。发现越权即停止读后续关联，保留使计划失败的原始事实。 */
  private Set<PermissionAssignments.Permission> plannedPermissions(
      RoleEntity role, Set<Long> ownIds, Set<String> systems) {
    FunctionalRoleGraph.Snapshot graph = FunctionalRoleGraph.reachable(role);
    Set<Long> enabled = graph.roles().values().stream().filter(RoleEntity::isEnabled)
        .map(RoleEntity::getId).collect(Collectors.toSet());
    Set<PermissionAssignments.Permission> facts = new LinkedHashSet<>();
    for (Long id : graph.inheritance().planned(role.getId(), enabled)) {
      List<PermissionAssignments.Permission> direct = permissionFacts(graph.roles().get(id));
      facts.addAll(direct);
      if (!PermissionAssignments.withinSubset(direct, ownIds, systems)) {
        break;
      }
    }
    return facts;
  }

  /** 仅在外层解引用实体，核心按不可变权限值判断。 */
  private List<PermissionAssignments.Permission> permissionFacts(RoleEntity role) {
    return role.getPermissions().stream().map(FunctionalEffectivePermissionService::permissionFacts).toList();
  }

  /** 资格只按系统登记和直接计划权限比较。 */
  private boolean withinDirectSubset(RoleEntity role, Set<Long> ownIds, Set<String> systems) {
    return PermissionAssignments.withinSubset(permissionFacts(role), ownIds, systems);
  }

  /** 返回不可改变的现有角色ID；客户端保留项仍由锁后的数据库集合重新核实。 */
  private UserRolesResult rolesView(CurrentIdentity actor, UserEntity user) {
    List<RoleResult> assigned =
        user.getRoles().stream()
            .sorted(Comparator.comparing(RoleEntity::getId))
            .map(this::roleResult)
            .toList();
    FunctionalPersonnelAuthority.AuthoritySnapshot operator = authority.snapshot(actor);
    Set<Long> ownIds = ownPermissionIds(actor);
    Set<Long> owners = Set.copyOf(scope.allowedIds(actor));
    Long departmentId = user.getDepartment().getId();
    Set<Long> ancestors = departments.ancestorIds(departmentId);
    Set<String> systems = applications.codes();
    boolean manageable = owners.contains(departmentId) && authority.canManage(operator, user);
    RoleAssignments.Delegation delegation = new RoleAssignments.Delegation(
        operator.level(), operator.administrator(), departmentId, owners, ancestors, ownIds, systems);
    List<Long> locked =
        user.getRoles().stream()
            .filter(role -> !manageable || blocked(role, delegation, Action.REVOKE))
            .map(RoleEntity::getId)
            .sorted()
            .toList();
    return new UserRolesResult(withRoles(user), assigned, locked);
  }

  /** 同名字段由课程CloneFactory映射，关系和状态在事务内显式补充。 */
  private UserWithRolesResult withRoles(UserEntity user) {
    UserWithRolesResult result = CloneFactory.copy(new UserWithRolesResult(), user);
    result.setEnabled(user.isEnabled());
    result.setDepartmentId(user.getDepartment().getId());
    result.setRoleIds(
        user.getRoles().stream().map(RoleEntity::getId).sorted().collect(Collectors.toList()));
    return result;
  }
}
