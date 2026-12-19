package com.municipal.rbaccore.r05;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalMaintenanceGuard;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredMaintenanceGuard;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** 核对两种写操作外壳对无参变更的锁、重鉴权和最后维护者保护顺序。 */
class R05ManagementWriteGuardTest {
  private static final String HEADER = "Bearer test";
  private static final String PATH = "/api/roles/{id}";
  private final CurrentIdentity actor = new CurrentIdentity(7L, "A", 1L);
  private final RequestContext context = mock(RequestContext.class);
  private final RequestContext.Operation operation = new RequestContext.Operation("PATCH", PATH);

  /** 缺失服务端操作时，即使身份有效也不得执行变更。 */
  @Test
  @DisplayName("TC-R05 函数式写入要求锁后具备服务端操作上下文和当前权限")
  void R05_functionalRechecksOperationAfterLocking() {
    FunctionalAuthenticationService auth = mock(FunctionalAuthenticationService.class);
    FunctionalEffectivePermissionService permissions =
        mock(FunctionalEffectivePermissionService.class);
    FunctionalDepartmentScopeService scope = mock(FunctionalDepartmentScopeService.class);
    FunctionalMaintenanceGuard guard = mock(FunctionalMaintenanceGuard.class);
    FunctionalGlobalManagementAccess access =
        new FunctionalGlobalManagementAccess(auth, context, permissions, scope, guard);
    when(auth.require(HEADER)).thenReturn(actor);
    when(permissions.allows(7L, operation.method(), PATH)).thenReturn(true);
    when(scope.isGlobal(actor)).thenReturn(true);
    List<String> changes = new ArrayList<>();
    assertThat(
            assertThrows(
                    BusinessException.class, () -> access.write(HEADER, () -> changes.add("未授权变更")))
                .getCode())
        .isEqualTo("SESSION_INVALID");
    assertThat(changes).isEmpty();

    when(context.operation()).thenReturn(operation);
    Supplier<String> change = mockChange();
    assertThat(access.write(HEADER, change)).isEqualTo("保存成功");
    InOrder order = inOrder(guard, auth, context, permissions, scope, change);
    order.verify(guard).lock();
    order.verify(auth).require(HEADER);
    order.verify(context).operation();
    order.verify(guard).lock();
    order.verify(auth).require(HEADER);
    order.verify(context).operation();
    order.verify(permissions).allows(7L, "PATCH", PATH);
    order.verify(scope).isGlobal(actor);
    order.verify(change).get();
    order.verify(guard).retainOne();

    // 同一有效身份在下一次写入取锁后已失权，不能复用上一次的允许决定。
    when(permissions.allows(7L, operation.method(), PATH)).thenReturn(false);
    BusinessException denied =
        assertThrows(BusinessException.class, () -> access.write(HEADER, change));
    assertThat(denied.getStatus()).isEqualTo(403);
    assertThat(denied.getCode()).isEqualTo("PERMISSION_DENIED");
    order.verify(guard).lock();
    order.verify(auth).require(HEADER);
    order.verify(context).operation();
    order.verify(permissions).allows(7L, "PATCH", PATH);
    order.verifyNoMoreInteractions();
  }

  /** 结构化无参入口同样需要在变更后执行完整维护能力检查。 */
  @Test
  @DisplayName("TC-R05 结构化写入在根锁内重验路由、全局范围并保护最后维护者")
  void R05_structuredChecksBeforeAndAfterMutation() {
    StructuredAuthenticationService auth = mock(StructuredAuthenticationService.class);
    StructuredEffectivePermissionService permissions =
        mock(StructuredEffectivePermissionService.class);
    StructuredDepartmentScopeService scope = mock(StructuredDepartmentScopeService.class);
    StructuredMaintenanceGuard guard = mock(StructuredMaintenanceGuard.class);
    StructuredGlobalManagementAccess access =
        new StructuredGlobalManagementAccess(auth, context, permissions, scope, guard);
    when(auth.require(HEADER)).thenReturn(actor);
    when(context.operation()).thenReturn(operation);
    when(permissions.allows(7L, operation.method(), PATH)).thenReturn(true);
    when(scope.isGlobal(actor)).thenReturn(true);
    Supplier<String> change = mockChange();

    assertThat(access.write(HEADER, change)).isEqualTo("保存成功");
    InOrder order = inOrder(guard, auth, context, permissions, scope, change);
    order.verify(guard).lock();
    order.verify(auth).require(HEADER);
    order.verify(context).operation();
    order.verify(permissions).allows(7L, "PATCH", PATH);
    order.verify(scope).isGlobal(actor);
    order.verify(change).get();
    order.verify(guard).retainOne();

    // 同一有效身份在下一次写入取锁后已失权，不能复用上一次的允许决定。
    when(permissions.allows(7L, operation.method(), PATH)).thenReturn(false);
    BusinessException denied =
        assertThrows(BusinessException.class, () -> access.write(HEADER, change));
    assertThat(denied.getStatus()).isEqualTo(403);
    assertThat(denied.getCode()).isEqualTo("PERMISSION_DENIED");
    order.verify(guard).lock();
    order.verify(auth).require(HEADER);
    order.verify(context).operation();
    order.verify(permissions).allows(7L, "PATCH", PATH);
    order.verifyNoMoreInteractions();
  }

  /** 将业务变更作为顺序校验的明确边界，保留其返回值。 */
  @SuppressWarnings("unchecked")
  private Supplier<String> mockChange() {
    Supplier<String> change = mock(Supplier.class);
    when(change.get()).thenReturn("保存成功");
    return change;
  }
}
