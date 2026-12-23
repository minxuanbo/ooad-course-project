package com.municipal.rbaccore.r32;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.role.RoleResult;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.AssignableRoleQuery;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import com.municipal.rbaccore.service.structured.security.StructuredMaintenanceGuard;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import com.municipal.rbaccore.service.structured.user.StructuredUserManagementService;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 使用真实仓储验证结构化候选查询。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R32StructuredCandidateJpaTest extends OrganizationManagementHttpFixture {
  /** 空有效权限集合应由真实SQL排除非空授权角色，不退回全量候选。 */
  @Test
  @DisplayName("TC-R32 结构化候选真实JPA对空权限集合只保留空授权角色")
  void R32_StructuredCandidateQueryWithNoEffectivePermissions() {
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              StructuredAuthenticationService auth =
                  org.mockito.Mockito.mock(StructuredAuthenticationService.class);
              CurrentIdentity actor = new CurrentIdentity(1L, "stage4-1", 1L);
              org.mockito.Mockito.when(auth.require("Bearer boundary")).thenReturn(actor);
              StructuredDepartmentScopeService scope =
                  org.mockito.Mockito.mock(StructuredDepartmentScopeService.class);
              org.mockito.Mockito.when(scope.allowedIds(actor)).thenReturn(List.of(1L, 2L, 3L));
              StructuredPersonnelAuthority authority =
                  org.mockito.Mockito.mock(StructuredPersonnelAuthority.class);
              org.mockito.Mockito.when(authority.snapshot(actor))
                  .thenReturn(new StructuredPersonnelAuthority.AuthoritySnapshot(1L, 5, true));
              org.mockito.Mockito.when(
                      authority.canManage(
                          org.mockito.ArgumentMatchers.any(
                              StructuredPersonnelAuthority.AuthoritySnapshot.class),
                          org.mockito.ArgumentMatchers.any()))
                  .thenReturn(true);
              StructuredUserManagementService service =
                  new StructuredUserManagementService(
                      () -> java.util.Set.of("rbac", "business"),
                      auth,
                      org.mockito.Mockito.mock(RequestContext.class),
                      org.mockito.Mockito.mock(StructuredEffectivePermissionService.class),
                      scope,
                      org.mockito.Mockito.mock(StructuredMaintenanceGuard.class),
                      userRows,
                      authority,
                      roleRows,
                      departmentRows,
                      org.mockito.Mockito.mock(
                          com.municipal.rbaccore.service.port.security.PasswordHashing.class));
              AssignableRoleQuery query = new AssignableRoleQuery();
              query.setSize(20);
              assertEquals(
                  List.of("custom"),
                  service.assignableRoles("Bearer boundary", 4L, query).getItems().stream()
                      .map(RoleResult::getCode)
                      .toList());
              status.setRollbackOnly();
            });
  }
}
