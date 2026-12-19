package com.municipal.rbaccore.shared;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApiResourceJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.port.identity.ApiOperationCatalog;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.ManagedApplications;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;

/** 同一组人员、角色和授权关联供结构化与函数式读取策略使用。 */
public abstract class PermissionProjectionBoundaryFixture {
  protected static final String USERS = "/api/users";
  protected static final String ROLES = "/api/roles";
  protected final ApiResourceJpaRepository apis = mock(ApiResourceJpaRepository.class);
  protected final UserJpaRepository users = mock(UserJpaRepository.class);
  protected final RoleJpaRepository roles = mock(RoleJpaRepository.class);
  protected final DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
  protected final PermissionJpaRepository permissions = mock(PermissionJpaRepository.class);
  protected final ManagedApplications registered = () -> Set.of("rbac");
  protected final ApiOperationCatalog operations = (system, operation) -> Optional.empty();
  protected final FunctionalEffectivePermissionService functional =
      new FunctionalEffectivePermissionService(
          apis, users, departments, permissions, registered, operations, roles);
  protected final StructuredEffectivePermissionService structured =
      new StructuredEffectivePermissionService(
          apis, users, departments, permissions, registered, operations, roles);
  protected final ApplicationSystemEntity rbac = new ApplicationSystemEntity("rbac", "权限");
  protected final ApplicationSystemEntity other = new ApplicationSystemEntity("other", "外部");
  protected final DepartmentEntity department = new DepartmentEntity("HQ", "总部");
  protected final UserEntity user = new UserEntity("U", "hash", "员工", department, true);
  protected final RoleEntity role = new RoleEntity("READER", "读者");
  protected final PermissionEntity read =
      new PermissionEntity(rbac, "rbac.users.read", "读取人员", PermissionType.API);

  /** 在内存中恢复一条启用的直接授权，查询输入按真实主键匹配。 */
  @BeforeEach
  protected void prepareFacts() {
    setField(rbac, "id", 1L);
    setField(other, "id", 2L);
    setField(department, "id", 3L);
    setField(user, "id", 4L);
    setField(role, "id", 5L);
    setField(read, "id", 6L);
    role.grantPermission(read);
    user.assignRole(role);
    when(users.findById(4L)).thenReturn(Optional.of(user));
    when(departments.ancestorIds(3L)).thenReturn(Set.of(3L));
  }
}
