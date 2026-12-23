package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.application.identity.DddApplicationIdentityService;
import com.municipal.rbaccore.service.ddd.application.identity.DddApplicationViewReader;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.identity.*;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.structured.identity.StructuredApplicationIdentityService;
import com.municipal.rbaccore.service.structured.identity.StructuredApplicationViewReader;
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.test.util.ReflectionTestUtils;

/** 准备两策略读取外部身份和目录时使用的最小有效授权。 */
public abstract class IdentityReadFixture {
  private static final String DEPARTMENT_USERS = "/auth/departments/{departmentId}/users";
  protected static final String INVALID_API = "/invalid";
  protected static final String HEADER = "Bearer identity-boundary";
  protected static final String SYSTEM = "external";

  /** 两策略使用各自事实模型，统一外部端口只提供目录和令牌输入。 */
  protected static final class Fixture {
    private final AuthenticationUseCase auth = mock(AuthenticationUseCase.class);
    private final IdentityTokenStore tokens = mock(IdentityTokenStore.class);
    private final RequestContext requests = mock(RequestContext.class);
    public final IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
    public final PermissionJpaRepository permissionRows = mock(PermissionJpaRepository.class);
    public final ApplicationSystemEntity entitySystem =
        new ApplicationSystemEntity(SYSTEM, "外部应用");
    public final PermissionEntity entityPermission =
        new PermissionEntity(entitySystem, "directory", "组织查询", PermissionType.API);
    public final StructuredApplicationIdentityService structured;
    public final DddApplicationIdentityService ddd;

    /** 最小有效直接映射让测试抵达目录边界，不通过跳过认证来构造结果。 */
    public Fixture() {
      when(tokens.system(HEADER)).thenReturn(SYSTEM);
      when(tokens.requireForSystem(HEADER, SYSTEM)).thenReturn(1L);
      CurrentIdentity actor = new CurrentIdentity(1L, "sample", 1L);
      when(auth.requireForSystem(HEADER, SYSTEM)).thenReturn(actor);
      ReflectionTestUtils.setField(entitySystem, "id", 1L);
      ReflectionTestUtils.setField(entityPermission, "id", 1L);
      ApiResourceEntity api = new ApiResourceEntity(entitySystem, "GET", DEPARTMENT_USERS);
      ReflectionTestUtils.setField(api, "id", 1L);
      entityPermission.mapApi(api);
      UserJpaRepository userRows = mock(UserJpaRepository.class);
      DepartmentEntity entityRoot = new DepartmentEntity("root", "根");
      ReflectionTestUtils.setField(entityRoot, "id", 1L);
      UserEntity entityUser = new UserEntity("sample", "encoded", "示例", entityRoot, true);
      when(userRows.findById(1L)).thenReturn(Optional.of(entityUser));
      when(permissionRows.directPermissions(1L, Set.of(1L), Set.of(SYSTEM)))
          .thenReturn(List.of(entityPermission));
      ApplicationSystemJpaRepository systemRows = mock(ApplicationSystemJpaRepository.class);
      when(systemRows.findByCode(SYSTEM)).thenReturn(Optional.of(entitySystem));
      StructuredDepartmentScopeService scope = mock(StructuredDepartmentScopeService.class);
      StructuredEffectivePermissionService effective =
          mock(StructuredEffectivePermissionService.class);
      RoleEntity entityRole = new RoleEntity("role", "外部角色");
      ReflectionTestUtils.setField(entityRole, "id", 1L);
      entityRole.grantPermission(entityPermission);
      entityUser.assignRole(entityRole);
      when(effective.activeRoleSources(entityUser))
          .thenReturn(Map.of(entityRole, Set.of(entityRole)));
      ApplicationPermissionCatalog catalog = mock(ApplicationPermissionCatalog.class);
      structured =
          new StructuredApplicationIdentityService(
              auth,
              tokens,
              () -> null,
              new StructuredApplicationViewReader(userRows, permissionRows, effective, catalog),
              systemRows,
              userRows,
              requests,
              directory,
              catalog,
              scope);

      ApplicationSystem system = new ApplicationSystem(1L, SYSTEM, "外部应用", true);
      ApiResource domainApi =
          new ApiResource(1L, system, new ApiResource.Route("GET", DEPARTMENT_USERS), true);
      Permission permission =
          new Permission(
              1L, system, null, "directory", "组织查询", Permission.Type.API, true, Set.of(domainApi));
      Department root = new Department(1L, "root", "根", null, Department.Type.HEADQUARTERS, false);
      User user =
          new User(
              1L,
              "sample",
              "encoded",
              "示例",
              null,
              null,
              root,
              true,
              Set.of(new Role(1L, "role", "外部角色", null, true, Set.of(permission))));
      AuthorizationRepository authorization = mock(AuthorizationRepository.class);
      when(authorization.facts(new User.Key(1L)))
          .thenReturn(Optional.of(new AuthorizationFacts(user)));
      OrganizationRepository organizations = mock(OrganizationRepository.class);
      ApplicationSystemRepository systems = mock(ApplicationSystemRepository.class);
      when(systems.catalog()).thenReturn(List.of(system));
      ApplicationPermissionCatalog dddOperations = mock(ApplicationPermissionCatalog.class);
      ddd =
          new DddApplicationIdentityService(
              auth,
              tokens,
              () -> null,
              new DddApplicationViewReader(authorization, dddOperations),
              mock(UserRepository.class),
              systems,
              requests,
              organizations,
              directory,
              dddOperations);
    }
  }
}
