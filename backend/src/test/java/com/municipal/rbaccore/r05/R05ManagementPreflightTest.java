package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.api.resource.ResourceController;
import com.municipal.rbaccore.api.resource.dto.ResourceSystemQueryDTO;
import com.municipal.rbaccore.api.role.RoleController;
import com.municipal.rbaccore.api.role.dto.RoleQueryDTO;
import com.municipal.rbaccore.infrastructure.web.ManagementPreflight;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.department.DepartmentUseCase;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationUseCase;
import com.municipal.rbaccore.service.port.resource.ResourceUseCase;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.port.role.RoleHierarchyUseCase;
import com.municipal.rbaccore.service.port.role.RoleUseCase;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.user.UserManagementUseCase;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/** 核对管理请求在参数绑定前的授权边界。 */
class R05ManagementPreflightTest {
  private static final String INVALID_API_ID_PATH = "/api/api-resources/not-an-id";
  private static final String API_RESOURCE_TEMPLATE = "/api/api-resources/{id}";
  private static final String PERMISSION_TREE = "/api/permissions/tree";
  private static final String ICON = "/favicon.ico";

  private static final String ROLES = "/api/roles";

  /** 已匹配资源路由却没有合法对象变量时，只执行入口检查，不伪造目标。 */
  @Test
  @DisplayName("TC-R05 API资源缺少路径变量保持入口鉴权")
  void R05_ApiResourceWithoutPathVariablesKeepsGate() throws Exception {
    ManagementAccessUseCase access = mock(ManagementAccessUseCase.class);
    ResourceUseCase resources = mock(ResourceUseCase.class);
    ManagementPreflight preflight =
        new ManagementPreflight(
            mock(AuthenticationUseCase.class),
            mock(ManagementAuthorization.class),
            access,
            mock(ApplicationConfigurationUseCase.class),
            resources,
            mock(UserManagementUseCase.class),
            mock(DepartmentUseCase.class),
            mock(RoleUseCase.class),
            mock(RoleHierarchyUseCase.class),
            mock(RoleConstraintUseCase.class),
            mock(AuditWriter.class));
    MockHttpServletRequest request =
        new MockHttpServletRequest("PATCH", INVALID_API_ID_PATH);
    request.addHeader("Authorization", "Bearer test");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, API_RESOURCE_TEMPLATE);
    HandlerMethod handler =
        new HandlerMethod(
            new ResourceController(resources),
            ResourceController.class.getMethod("tree", String.class, ResourceSystemQueryDTO.class));
    assertTrue(preflight.preHandle(request, new MockHttpServletResponse(), handler));
    verify(access).require("Bearer test");
    verifyNoInteractions(resources);
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, PERMISSION_TREE);
    request.setAttribute(
        HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, java.util.Map.of("id", "9"));
    assertTrue(preflight.preHandle(request, new MockHttpServletResponse(), handler));
    verify(access, times(2)).require("Bearer test");
    verifyNoInteractions(resources);
  }

  /** 静态资源与非管理方法不应触发后台权限检查。 */
  @Test
  @DisplayName("TC-R05 预鉴权不干预静态资源和未纳入管理的处理器")
  void R05_IgnoresUnmanagedHandlers() throws Exception {
    ManagementAccessUseCase access = mock(ManagementAccessUseCase.class);
    ResourceUseCase resources = mock(ResourceUseCase.class);
    UserManagementUseCase users = mock(UserManagementUseCase.class);
    DepartmentUseCase departments = mock(DepartmentUseCase.class);
    AuditWriter audit = mock(AuditWriter.class);
    ManagementPreflight preflight =
        new ManagementPreflight(
            mock(AuthenticationUseCase.class),
            mock(ManagementAuthorization.class),
            access,
            mock(ApplicationConfigurationUseCase.class),
            resources,
            users,
            departments,
            mock(RoleUseCase.class),
            mock(RoleHierarchyUseCase.class),
            mock(RoleConstraintUseCase.class),
            audit);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ICON);
    MockHttpServletResponse response = new MockHttpServletResponse();
    assertTrue(preflight.preHandle(request, response, new Object()));
    assertTrue(
        preflight.preHandle(
            request,
            response,
            new HandlerMethod(new Object(), Object.class.getMethod("toString"))));
    verifyNoInteractions(access, resources, users, departments, mock(RoleUseCase.class), audit);
  }

  /** 没有Spring路径变量时仍检查入口权限，不能从其他属性猜目标ID。 */
  @Test
  @DisplayName("TC-R05 缺少合法路径变量时只检查管理入口，不伪造对象目标")
  void R05_MissingPathVariablesKeepRouteGate() throws Exception {
    ManagementAccessUseCase access = mock(ManagementAccessUseCase.class);
    ResourceUseCase resources = mock(ResourceUseCase.class);
    RoleUseCase roles = mock(RoleUseCase.class);
    ManagementPreflight preflight =
        new ManagementPreflight(
            mock(AuthenticationUseCase.class),
            mock(ManagementAuthorization.class),
            access,
            mock(ApplicationConfigurationUseCase.class),
            resources,
            mock(UserManagementUseCase.class),
            mock(DepartmentUseCase.class),
            roles,
            mock(RoleHierarchyUseCase.class),
            mock(RoleConstraintUseCase.class),
            mock(AuditWriter.class));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ROLES);
    request.addHeader("Authorization", "Bearer test");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, ROLES);
    HandlerMethod handler =
        new HandlerMethod(
            new RoleController(mock(RoleUseCase.class)),
            RoleController.class.getMethod("list", String.class, RoleQueryDTO.class));
    assertTrue(preflight.preHandle(request, new MockHttpServletResponse(), handler));
    verify(roles).checkTarget("Bearer test", null, false);
    verifyNoInteractions(access);
    verifyNoInteractions(resources);
  }

  /** 目标预检已包含全局及API门禁，同次请求不先重复执行全局预检。 */
  @Test
  @DisplayName("TC-R05 系统目录目标只调用包含实际API门禁的目标检查")
  void R05_SystemTargetDoesNotRepeatGlobalGate() throws Exception {
    ManagementAccessUseCase access = mock(ManagementAccessUseCase.class);
    ResourceUseCase resources = mock(ResourceUseCase.class);
    ManagementPreflight preflight =
        new ManagementPreflight(
            mock(AuthenticationUseCase.class),
            mock(ManagementAuthorization.class),
            access,
            mock(ApplicationConfigurationUseCase.class),
            resources,
            mock(UserManagementUseCase.class),
            mock(DepartmentUseCase.class),
            mock(RoleUseCase.class),
            mock(RoleHierarchyUseCase.class),
            mock(RoleConstraintUseCase.class),
            mock(AuditWriter.class));
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", PERMISSION_TREE);
    request.addHeader("Authorization", "Bearer test");
    request.addParameter("systemId", "9");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, PERMISSION_TREE);
    request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of());
    HandlerMethod handler =
        new HandlerMethod(
            new ResourceController(resources),
            ResourceController.class.getMethod("tree", String.class, ResourceSystemQueryDTO.class));
    assertTrue(preflight.preHandle(request, new MockHttpServletResponse(), handler));
    verify(resources).checkSystemTarget("Bearer test", 9L);
    verifyNoInteractions(access);
  }
}
