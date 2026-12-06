package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.department.*;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.department.StructuredDepartmentService;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.service.structured.user.StructuredUserManagementService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.test.util.ReflectionTestUtils;

/** 结构化组织读写边界测试共用的服务与仓储夹具。 */
public abstract class StructuredOrganizationFixture {
  protected static final String HEADER = "Bearer unit-boundary";
  protected static final RbacCatalog.Route CREATE = new RbacCatalog.Route("POST", "/api/departments");
  protected static final RbacCatalog.Route EDIT =
      new RbacCatalog.Route("PATCH", "/api/departments/{id}");
  protected static final RbacCatalog.Route DELETE =
      new RbacCatalog.Route("DELETE", "/api/departments/{id}");

  /** 断言稳定业务码，避免任意异常也被计为安全拒绝。 */
  protected void assertCode(String code, org.junit.jupiter.api.function.Executable operation) {
    assertEquals(code, assertThrows(BusinessException.class, operation).getCode());
  }

  /** 构造有明确身份的组织事实。 */
  protected static DepartmentEntity department(
      Long id, DepartmentEntity parent, DepartmentType type) {
    DepartmentEntity result = new DepartmentEntity("d" + id, "部门" + id);
    ReflectionTestUtils.setField(result, "id", id);
    result.setType(type);
    result.moveTo(parent);
    return result;
  }

  /** 应用启停是持久化事实，不能以编码是否常见替代。 */
  protected static ApplicationSystemEntity application(Long id, String code, boolean enabled) {
    ApplicationSystemEntity result = new ApplicationSystemEntity(code, code);
    ReflectionTestUtils.setField(result, "id", id);
    result.setEnabled(enabled);
    return result;
  }

  /** 权限保持真实可变实体结构以验证关系与锁定投影。 */
  protected static PermissionEntity permission(Long id, ApplicationSystemEntity system) {
    PermissionEntity result = new PermissionEntity(system, "p" + id, "权限", PermissionType.BUTTON);
    ReflectionTestUtils.setField(result, "id", id);
    return result;
  }

  /** 同一请求的组织和能力输入，不用它证明数据库外键或回滚。 */
  public static final class Fixture {
    public final DepartmentEntity root = department(1L, null, DepartmentType.HEADQUARTERS);
    public final DepartmentEntity child = department(2L, root, DepartmentType.DEPARTMENT);
    private final DepartmentEntity project = department(3L, child, DepartmentType.PROJECT);
    public final CurrentIdentity actor = new CurrentIdentity(1L, "admin", 1L);
    public final UserEntity target = new UserEntity("target", "encoded", "目标人员", child, true);
    public final DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
    private final UserJpaRepository users = mock(UserJpaRepository.class);
    public final RoleJpaRepository roles = mock(RoleJpaRepository.class);
    public final StructuredAuthenticationService auth =
        mock(StructuredAuthenticationService.class);
    public final StructuredDepartmentScopeService scope =
        mock(StructuredDepartmentScopeService.class);
    public final StructuredPersonnelAuthority authority = mock(StructuredPersonnelAuthority.class);
    public final StructuredEffectivePermissionService permissions =
        mock(StructuredEffectivePermissionService.class);
    public final StructuredMaintenanceGuard guard = mock(StructuredMaintenanceGuard.class);
    public final RequestContext requests = mock(RequestContext.class);
    public final StructuredDepartmentService departmentService;
    public final StructuredUserManagementService userService;

    /** 显式默认能力使每个变体只改变待核对的一个条件。 */
    public Fixture() {
      when(auth.require(HEADER)).thenReturn(actor);
      when(scope.allowedIds(actor)).thenReturn(List.of(1L, 2L, 3L));
      when(scope.isGlobal(actor)).thenReturn(true);
      when(scope.trustedRootId()).thenReturn(1L);
      when(scope.directoryIds(1L)).thenReturn(List.of(1L, 2L, 3L));
      when(authority.level(actor)).thenReturn(5);
      when(authority.snapshot(actor))
          .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
      when(permissions.routes(1L)).thenReturn(Set.of(CREATE, EDIT, DELETE));
      when(permissions.allows(any(), any(), any())).thenReturn(true);
      when(requests.operation())
          .thenReturn(new RequestContext.Operation("PATCH", "/api/departments/{id}"));
      when(departments.findAllById(List.of(1L, 2L, 3L))).thenReturn(List.of(root, child, project));
      when(departments.findById(2L)).thenReturn(Optional.of(child));
      ReflectionTestUtils.setField(target, "id", 2L);
      when(users.findById(2L)).thenReturn(Optional.of(target));
      departmentService =
          new StructuredDepartmentService(
              departments, users, roles, auth, scope, authority, permissions, guard, requests);
      userService =
          new StructuredUserManagementService(
              () -> Set.of("rbac"),
              auth,
              requests,
              permissions,
              scope,
              guard,
              users,
              authority,
              roles,
              departments,
              mock(PasswordHashing.class));
    }
  }
}
