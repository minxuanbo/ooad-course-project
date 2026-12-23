package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.department.FunctionalDepartmentService;
import com.municipal.rbaccore.service.functional.security.*;
import com.municipal.rbaccore.service.functional.user.FunctionalUserManagementService;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.test.util.ReflectionTestUtils;

/** 函数式服务的根部门、直属节点和人员事实，范围与级别由真实策略计算。 */
public abstract class FunctionalOrganizationFixture {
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

  private static final String DEPARTMENT = "/api/departments/{id}";

  protected final DepartmentEntity root = department(1L, null, DepartmentType.HEADQUARTERS);
  protected final DepartmentEntity child = department(2L, root, DepartmentType.DEPARTMENT);
  protected final CurrentIdentity actor = new CurrentIdentity(1L, "operator", 1L);
  protected final UserEntity operator = new UserEntity("operator", "encoded", "操作员", root, true);
  protected final UserEntity target = new UserEntity("target", "encoded", "员工", child, true);
  protected final RoleEntity base = new RoleEntity("base", "基础角色");
  protected final DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
  protected final ImportSourceJpaRepository sources = mock(ImportSourceJpaRepository.class);
  protected final UserJpaRepository users = mock(UserJpaRepository.class);
  protected final RoleJpaRepository roles = mock(RoleJpaRepository.class);
  protected final RequestContext requests = mock(RequestContext.class);
  protected final FunctionalAuthenticationService auth =
      mock(FunctionalAuthenticationService.class);
  protected final FunctionalEffectivePermissionService permissions =
      mock(FunctionalEffectivePermissionService.class);
  protected final FunctionalDepartmentScopeService scope =
      new FunctionalDepartmentScopeService(departments, sources);
  protected final FunctionalPersonnelAuthority authority =
      new FunctionalPersonnelAuthority(users, scope);
  protected final FunctionalWriteService writes = new FunctionalWriteService(mock(MaintenanceProtection.class));
  protected final PasswordHashing encoder = mock(PasswordHashing.class);
  protected final FunctionalDepartmentService organization =
      new FunctionalDepartmentService(
          departments, users, roles, auth, scope, authority, permissions, writes, requests);
  protected final FunctionalUserManagementService personnel =
      new FunctionalUserManagementService(
          () -> Set.of("rbac"),
          auth,
          requests,
          permissions,
          scope,
          writes,
          users,
          authority,
          roles,
          departments,
          encoder);

  /** 初始为可信根五级人员，测试按场景撤回实际路由、级别或组织资格。 */
  protected FunctionalOrganizationFixture() {
    ReflectionTestUtils.setField(operator, "id", 1L);
    ReflectionTestUtils.setField(target, "id", 2L);
    ReflectionTestUtils.setField(base, "id", 5L);
    base.setManagementLevel(5);
    operator.assignRole(base);
    when(users.findById(1L)).thenReturn(Optional.of(operator));
    when(users.findById(2L)).thenReturn(Optional.of(target));
    when(auth.require(HEADER)).thenReturn(actor);
    when(requests.operation())
        .thenReturn(new RequestContext.Operation("PATCH", DEPARTMENT));
    when(permissions.allows(any(), any(), any())).thenReturn(true);
    when(permissions.routes(1L)).thenReturn(Set.of(CREATE, EDIT, DELETE));
    when(sources.findByKindAndSourceKey(ImportSourceEntity.Kind.ORGANIZATION, "总公司"))
        .thenReturn(Optional.of(ImportSourceEntity.organization("总公司", 1, "hash", "{}", root)));
    when(departments.countByDeletedFalse()).thenReturn(2L);
    when(departments.subtreeIds(1L)).thenReturn(List.of(1L, 2L));
    when(departments.findAllById(List.of(1L, 2L))).thenReturn(List.of(root, child));
    when(departments.findById(2L)).thenReturn(Optional.of(child));
  }
}
