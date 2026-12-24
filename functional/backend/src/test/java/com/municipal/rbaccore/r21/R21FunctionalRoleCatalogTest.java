package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleService;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.ApplicationPermissionCatalog;
import com.municipal.rbaccore.service.port.role.ReplaceRolePermissionsCommand;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 用空目录验证函数式角色服务只对候选权限检查应用登记。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R21FunctionalRoleCatalogTest extends RoleManagementHttpFixture {
  /** 缺少路由时不准读详情，目录缺项时拒绝重新选入该权限，允许清空。 */
  @Test
  @DisplayName("TC-R21 函数式读取要求实际路由，替换时只检查候选权限所属应用")
  void R21_requiresRouteAndChecksOnlySelectedApplications() {
    long target = account("r12-existing", rootId, List.of(permissionIds.get("rbac.users.read")));
    List<Long> original = savedIds(target);
    assertTrue(original.contains(permissionIds.get("rbac.users.read")));
    CurrentIdentity actor = new CurrentIdentity(1L, "operator", rootId);
    FunctionalAuthenticationService auth = mock(FunctionalAuthenticationService.class);
    when(auth.require("header")).thenReturn(actor);
    RequestContext context = mock(RequestContext.class);
    FunctionalGlobalManagementAccess access = mock(FunctionalGlobalManagementAccess.class);
    doAnswer(call -> call.<Function<CurrentIdentity, ?>>getArgument(1).apply(actor))
        .when(access)
        .writeAsActor(eq("header"), any());
    FunctionalRoleService service =
        new FunctionalRoleService(
            Set::of,
            roles,
            permissions,
            access,
            auth,
            mock(FunctionalEffectivePermissionService.class),
            context,
            mock(FunctionalPersonnelAuthority.class),
            departments,
            mock(ApplicationPermissionCatalog.class));

    BusinessException missingRoute =
        assertThrows(BusinessException.class, () -> service.selected("header", target));
    assertEquals("SESSION_INVALID", missingRoute.getCode());

    ReplaceRolePermissionsCommand reselect = new ReplaceRolePermissionsCommand();
    reselect.setIds(original);
    TransactionTemplate transaction = new TransactionTemplate(transactions);
    BusinessException failure =
        assertThrows(
            BusinessException.class,
            () ->
                transaction.execute(status -> service.replacePermissions("header", target, reselect)));
    assertEquals(400, failure.getStatus());
    assertEquals("INVALID_ARGUMENT", failure.getCode());
    assertEquals(original, savedIds(target));

    ReplaceRolePermissionsCommand clear = new ReplaceRolePermissionsCommand();
    clear.setIds(List.of());
    transaction.executeWithoutResult(status -> service.replacePermissions("header", target, clear));
    assertTrue(savedIds(target).isEmpty());
  }
}
