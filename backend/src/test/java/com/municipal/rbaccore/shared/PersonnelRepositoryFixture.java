package com.municipal.rbaccore.shared;

import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.*;
import com.municipal.rbaccore.service.structured.user.StructuredUserManagementService;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.security.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.test.util.ReflectionTestUtils;

/** 人员仓储测试使用的根部门、直属节点和人员事实，范围与级别由真实策略计算。 */
public abstract class PersonnelRepositoryFixture extends StructuredOrganizationFixture {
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
  protected final StructuredAuthenticationService auth =
      mock(StructuredAuthenticationService.class);
  protected final StructuredEffectivePermissionService permissions =
      mock(StructuredEffectivePermissionService.class);
  protected final StructuredDepartmentScopeService scope =
      new StructuredDepartmentScopeService(departments, sources);
  protected final StructuredPersonnelAuthority authority =
      new StructuredPersonnelAuthority(users, scope);
  protected final StructuredMaintenanceGuard guard = mock(StructuredMaintenanceGuard.class);
  protected final PasswordHashing encoder = mock(PasswordHashing.class);
  protected final StructuredUserManagementService personnel =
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
          encoder);

  /** 初始为可信根五级人员，测试按场景撤回实际路由、级别或组织资格。 */
  protected PersonnelRepositoryFixture() {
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
