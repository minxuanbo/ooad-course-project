package com.municipal.rbaccore.r29;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.security.*;
import com.municipal.rbaccore.service.functional.user.FunctionalUserManagementService;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 在隔离 MySQL 上验证空权限集合对候选总数和内容的限制。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R29FunctionalEmptyPermissionCandidatesTest extends PersonnelManagementHttpFixture {
  @Autowired
  private RoleJpaRepository roleRows;
  @Autowired
  private UserJpaRepository userRows;
  @Autowired
  private PermissionJpaRepository permissionRows;
  @Autowired
  private ImportSourceJpaRepository sources;
  @Autowired
  private ApiResourceJpaRepository apiRows;

  /** 直接测试准入后的候选查询，空权限不匹配任何携带有效权限的角色。 */
  @Test
  @DisplayName("TC-R29 空权限只能委派空角色，候选总数和内容一致")
  void R29_zeroPermissionsExcludeAllRolesWithActivePermissions() {
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            transaction -> {
              transaction.setRollbackOnly();
              long emptyId = role("empty-base", List.of(), true);
              role("empty-with-login", List.of(permissionIds.get("rbac.login")), true);
              long manager = account("empty-manager", childId, List.of(emptyId));
              RoleEntity custom = new RoleEntity("empty-custom", "部门委派");
              custom.setDepartmentRule(grandchildId, true);
              roleRows.save(custom);

              AssignableRoleQuery query = new AssignableRoleQuery();
              query.setSize(10);
              query.setQ("empty-");
              AssignableRolePageResult page =
                  functionalCandidates(manager)
                      .assignableRoles("Bearer manager", employeeUserId, query);
              assertEquals(2, page.getTotal());
              assertEquals(
                  List.of(emptyId, custom.getId()),
                  page.getItems().stream().map(item -> item.getId()).toList());
            });
  }

  /** 在查询边界给定已识别的操作人，级别、归属与权限子集由真实数据库装载。 */
  private FunctionalUserManagementService functionalCandidates(long manager) {
    FunctionalAuthenticationService auth = mock(FunctionalAuthenticationService.class);
    when(auth.require("Bearer manager"))
        .thenReturn(new CurrentIdentity(manager, "empty-manager", childId));
    FunctionalDepartmentScopeService scope =
        new FunctionalDepartmentScopeService(departments, sources);
    ManagedApplications applications = () -> Set.of("rbac");
    FunctionalEffectivePermissionService permissions =
        new FunctionalEffectivePermissionService(
            apiRows,
            userRows,
            departments,
            permissionRows,
            applications,
            mock(ApplicationPermissionCatalog.class),
            roleRows);
    return new FunctionalUserManagementService(
        applications,
        auth,
        mock(RequestContext.class),
        permissions,
        scope,
        mock(FunctionalWriteService.class),
        userRows,
        new FunctionalPersonnelAuthority(userRows, scope),
        roleRows,
        departments,
        mock(PasswordHashing.class));
  }
}
