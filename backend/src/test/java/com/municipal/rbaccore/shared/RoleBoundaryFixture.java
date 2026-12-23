package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.application.role.DddRoleService;
import com.municipal.rbaccore.service.ddd.application.security.DddManagementAccess;
import com.municipal.rbaccore.service.ddd.application.support.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.role.*;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.role.StructuredRoleService;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.service.structured.user.StructuredUserManagementService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.test.util.ReflectionTestUtils;

/** Structured 与 DDD 角色边界测试共用的实体、领域对象及端口夹具。 */
public abstract class RoleBoundaryFixture {
  private static final String ROLE_LIST = "/api/roles";

  protected static final String HEADER = "Bearer department-boundary";
  protected final Department root = department(1L, null, false);
  protected final Department child = department(2L, 1L, false);

  /** 构造明确来源的部门，异常事实只在测试替身中使用。 */
  protected Department department(Long id, Long parent, boolean deleted) {
    return new Department(
        id,
        "d" + id,
        "部门" + id,
        parent,
        parent == null ? Department.Type.HEADQUARTERS : Department.Type.DEPARTMENT,
        deleted);
  }

  /** 使用显式归属模拟历史坏关联，数据库新写入口仍有约束。 */
  protected Role role(Department owner) {
    return new Role(
        9L,
        "department-role",
        "部门角色",
        null,
        true,
        Set.of(),
        Role.Type.DEPARTMENT_CUSTOM,
        owner,
        null);
  }

  /** 不含个人资料的固定用例主体。 */
  protected User user(Department department, Set<Role> roles) {
    return new User(1L, "actor", "encoded", "操作者", null, null, department, true, roles);
  }

  /** 所属字段不由角色名称推断。 */
  protected static DepartmentEntity entityDepartment(Long id, boolean deleted) {
    DepartmentEntity result = new DepartmentEntity("d" + id, "部门" + id);
    ReflectionTestUtils.setField(result, "id", id);
    result.setDeleted(deleted);
    result.setType(DepartmentType.DEPARTMENT);
    return result;
  }

  /** 已有坏数据无法经正常写入口建立，以反射表达仓储读出的故障事实。 */
  protected static RoleEntity entityRole(DepartmentEntity owner) {
    RoleEntity result = new RoleEntity("department-role", "部门角色");
    ReflectionTestUtils.setField(result, "id", 9L);
    ReflectionTestUtils.setField(result, "type", RoleType.DEPARTMENT_CUSTOM);
    ReflectionTestUtils.setField(result, "ownerDepartment", owner);
    return result;
  }

  /** 部门角色创建请求的已校验应用命令。 */
  protected CreateRoleCommand create() {
    CreateRoleCommand command = new CreateRoleCommand();
    command.setCode("created");
    command.setName("新角色");
    command.setType(RoleType.DEPARTMENT_CUSTOM);
    return command;
  }

  /** 只接受明确业务错误码，防止把NPE误记为安全拒绝。 */
  protected void assertCode(String expected, org.junit.jupiter.api.function.Executable action) {
    assertEquals(expected, assertThrows(BusinessException.class, action).getCode());
  }

  /** 结构化用例以真实实体表达关系，替身只控制仓储与门禁事实。 */
  public static final class StructuredFixture {
    public final CurrentIdentity actor = new CurrentIdentity(1L, "actor", 1L);
    public final DepartmentEntity owner = entityDepartment(2L, false);
    private final DepartmentEntity targetDepartment = entityDepartment(1L, false);
    public final UserEntity target =
        new UserEntity("target", "encoded", "目标", targetDepartment, true);
    public final StructuredAuthenticationService auth =
        mock(StructuredAuthenticationService.class);
    public final StructuredDepartmentScopeService scope =
        mock(StructuredDepartmentScopeService.class);
    public final StructuredPersonnelAuthority authority = mock(StructuredPersonnelAuthority.class);
    public final StructuredEffectivePermissionService effective =
        mock(StructuredEffectivePermissionService.class);
    public final RequestContext requests = mock(RequestContext.class);
    public final RoleJpaRepository roles = mock(RoleJpaRepository.class);
    public final UserJpaRepository users = mock(UserJpaRepository.class);
    public final DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
    public final PermissionJpaRepository permissionRows = mock(PermissionJpaRepository.class);
    public final StructuredRoleService service;
    public final StructuredUserManagementService personnel;

    /** 默认具有真实路由资格，测试分别改变级别、归属和祖先事实。 */
    public StructuredFixture() {
      when(auth.require(HEADER)).thenReturn(actor);
      when(scope.isGlobal(actor)).thenReturn(true);
      when(scope.allowedIds(actor)).thenReturn(List.of(1L, 2L));
      when(authority.level(actor)).thenReturn(5);
      when(authority.snapshot(actor))
          .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
      when(authority.canManage(any(StructuredPersonnelAuthority.AuthoritySnapshot.class), any()))
          .thenReturn(true);
      when(effective.allows(any(), any(), any())).thenReturn(true);
      when(requests.operation()).thenReturn(new RequestContext.Operation("GET", ROLE_LIST));
      when(departments.findById(2L)).thenReturn(Optional.of(owner));
      when(departments.findById(1L)).thenReturn(Optional.of(targetDepartment));
      when(departments.ancestorIds(1L)).thenReturn(Set.of(1L, 2L));
      ReflectionTestUtils.setField(target, "id", 2L);
      when(users.findById(2L)).thenReturn(Optional.of(target));
      StructuredGlobalManagementAccess access = new StructuredGlobalManagementAccess(
          auth, requests, effective, scope, mock(StructuredMaintenanceGuard.class));
      service =
          new StructuredRoleService(
              () -> Set.of("rbac"),
              roles,
              permissionRows,
              access,
              auth,
              effective,
              requests,
              authority,
              departments,
              mock(ApplicationPermissionCatalog.class));
      personnel =
          new StructuredUserManagementService(
              () -> Set.of("rbac"),
              auth,
              requests,
              effective,
              scope,
              mock(StructuredMaintenanceGuard.class),
              users,
              authority,
              roles,
              departments,
              mock(PasswordHashing.class));
    }
  }

  /** DDD门禁输入仅来自领域对象与端口，不引用实体作为领域决策。 */
  public final class DddFixture {
    public final CurrentIdentity actor = new CurrentIdentity(1L, "actor", 1L);
    public final UserRepository users = mock(UserRepository.class);
    public final RoleRepository roles = mock(RoleRepository.class);
    public final OrganizationRepository organizations = mock(OrganizationRepository.class);
    public final DddRequestAccess requests = mock(DddRequestAccess.class);
    public final DddRoleService service;

    /** 使用实际写编排和可信根门禁，测试替身提供事务和仓储事实。 */
    public DddFixture() {
      when(requests.require(HEADER)).thenReturn(actor);
      when(organizations.load()).thenReturn(new OrganizationFacts(1L, List.of(root, child)));
      DddManagementAccess access = new DddManagementAccess(requests, new DddScope(organizations));
      DddWrite writes = new DddWrite(mock(MaintenanceProtection.class), requests, access);
      service =
          new DddRoleService(
              () -> Set.of("rbac"),
              roles,
              mock(PermissionRepository.class),
              access,
              writes,
              requests,
              users,
              organizations,
              mock(ApplicationPermissionCatalog.class));
    }
  }
}
