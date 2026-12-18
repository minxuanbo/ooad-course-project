package com.municipal.rbaccore.service.structured.identity;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationSystemJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.auth.LoginCommand;
import com.municipal.rbaccore.service.port.cache.AuthorizationVersion;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.*;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 通用应用身份事务脚本，仅处理已登记应用的账号、角色与权限事实。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
@ConditionalOnProperty(name = "app.identity.enabled", havingValue = "true")
public class StructuredApplicationIdentityService implements ApplicationIdentityUseCase {
  private final AuthenticationUseCase authentication;
  private final IdentityTokenStore tokens;
  private final AuthorizationVersion versions;
  private final StructuredApplicationViewReader views;
  private final ApplicationSystemJpaRepository systems;
  private final UserJpaRepository users;
  private final RequestContext requests;
  private final IdentityDirectoryGateway directory;
  private final ApiOperationCatalog operations;
  private final StructuredDepartmentScopeService scope;

  /** 凭据正确、应用启用且已有有效授权时签发独立受众令牌。 */
  @Override
  public ApplicationLoginResult login(LoginCommand command, String system) {
    IdentityTokenStore.LoginAttempt login = tokens.beginLogin();
    requireSystem(system);
    requests.application(system);
    CurrentIdentity actor = authentication.verify(command);
    views.requireAccess(actor.id(), system);
    return new ApplicationLoginResult(
        login.issue(actor.id(), system), "Bearer", tokens.expiresIn());
  }

  /** 当前角色和权限由最新授权链计算，令牌只定位账号与受众。 */
  @Override
  public ApplicationIdentityResult current(String header) {
    String system = tokens.system(header);
    if (RbacCatalog.SYSTEM_CODE.equals(system)) throw BusinessException.unauthorized();
    requireSystem(system);
    requests.application(system);
    Long id = authentication.requireForSystem(header, system).id();
    StructuredApplicationViewReader.Access access = views.requireAccess(id, system);
    return views.view(id, system, versions.current(), access);
  }

  /** 未授予、停用或未知权限均返回false。 */
  @Override
  public boolean allowed(String header, String code) {
    boolean allowed = current(header).permissions().contains(code);
    requests.permissionCheck(allowed);
    return allowed;
  }

  /** 身份最小查询由本应用的实际API映射控制，不内置任何业务权限短码。 */
  @Override
  public ApplicationUserResult user(String header, Long id) {
    requireRoute(header, "/auth/users/{userId}");
    if (id == null) throw new BusinessException(404, "IDENTITY_USER_NOT_FOUND", "统一身份用户不存在");
    UserEntity user =
        users
            .findById(id)
            .orElseThrow(() -> new BusinessException(404, "IDENTITY_USER_NOT_FOUND", "统一身份用户不存在"));
    return new ApplicationUserResult(user.getId().toString(), user.getUsername(), user.getName());
  }

  /** 撤销当前外部身份不要求仍有业务授权，不会销毁另一个应用的会话。 */
  @Override
  public void logout(String header) {
    String system = tokens.system(header);
    if (RbacCatalog.SYSTEM_CODE.equals(system)) throw BusinessException.unauthorized();
    tokens.requireForSystem(header, system);
    requests.application(system);
    tokens.revoke(header);
  }

  /** 通过本应用鉴权后，按可信根或有效父节点逐层查询，计数与条目共用快照。 */
  @Override
  public ApplicationDirectoryPage<ApplicationDepartmentResult> departments(
      String header, Long parentId, String keyword, int page, int pageSize) {
    requireRoute(header, "/auth/departments");
    Long rootId = null;
    if (parentId == null) {
      rootId = scope.trustedRootId();
      if (directory.department(rootId).filter(department -> department.parentId() == null).isEmpty()) {
        throw BusinessException.scopeDenied();
      }
    } else {
      requireDepartment(parentId);
    }
    return directory.departments(rootId, parentId, keyword, page, pageSize);
  }

  /** 先查本应用对应API授权，再查询指定有效部门的直属用户。 */
  @Override
  public ApplicationDirectoryPage<ApplicationDepartmentUserResult> departmentUsers(
      String header, Long departmentId, String keyword, int page, int pageSize) {
    requireRoute(header, "/auth/departments/{departmentId}/users");
    requireDepartment(departmentId);
    return directory.users(departmentId, keyword, page, pageSize);
  }

  /** 从已核验准入的投影中筛选当前受众的全局权限码。 */
  @Override
  public List<String> apiPermissions(String header) {
    ApplicationIdentityResult identity = current(header);
    Set<String> codes = operations.apiCodes(identity.system());
    return identity.permissions().stream().filter(codes::contains).distinct().sorted().toList();
  }

  /** 读取操作元数据后用当前直接映射判断，全局放行不代替课程对象级授权。 */
  @Override
  public boolean apiAllowed(String header, String operationId) {
    ApplicationIdentityResult identity = current(header);
    Set<String> codes = operations.apiCodes(identity.system());
    if (codes.contains(operationId)) {
      boolean granted = identity.permissions().contains(operationId);
      requests.permissionCheck(granted);
      return granted;
    }
    ApiOperationCatalog.Operation operation =
        operations
            .find(identity.system(), operationId)
            .orElseThrow(
                () -> new BusinessException(404, "API_OPERATION_NOT_FOUND", "没有找到对应的API操作"));
    boolean gated =
        operation.requiresPermission()
            && (operation.permissionRoles().isEmpty()
                || identity.operationRoleCodes().stream()
                    .anyMatch(operation.permissionRoles()::contains));
    boolean allowed = !gated || identity.allowsRoute(operation.method(), operation.path());
    requests.permissionCheck(allowed);
    return allowed;
  }

  /** 实际目录或查人操作必须有本应用API映射，最终判定统一进入鉴权日志。 */
  private void requireRoute(String header, String path) {
    ApplicationIdentityResult identity = current(header);
    boolean allowed = identity.allowsRoute("GET", path);
    requests.authorizationDecision(allowed);
    if (!allowed) throw BusinessException.forbidden();
  }

  /** 已通过本应用目录鉴权后，未知和删除部门均按不存在处理。 */
  private void requireDepartment(Long id) {
    if (directory.department(id).isEmpty()) {
      throw new BusinessException(404, "IDENTITY_DEPARTMENT_NOT_FOUND", "统一身份部门不存在");
    }
  }

  /** 管理端必须沿原管理准入登录；外部应用按登记状态核实。 */
  private void requireSystem(String code) {
    if (RbacCatalog.SYSTEM_CODE.equals(code))
      throw BusinessException.bad("INVALID_ARGUMENT", "管理端请使用管理登录接口");
    if (systems
        .findByCode(code)
        .filter(
            system ->
                system.isEnabled() && system.getConnectionStatus() == ConnectionStatus.CONNECTED)
        .isEmpty())
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "应用未登记或未启用");
  }
}
