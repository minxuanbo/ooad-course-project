package com.municipal.rbaccore.service.fullpower.application.identity;

import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.repository.*;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.auth.LoginCommand;
import com.municipal.rbaccore.service.port.cache.AuthorizationVersion;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.identity.*;
import com.municipal.rbaccore.service.port.security.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 通用身份用例仅编排领域仓储与纯领域投影，不依赖JPA或任何课程模型。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
@ConditionalOnProperty(name = "app.identity.enabled", havingValue = "true")
public class FullPowerApplicationIdentityService implements ApplicationIdentityUseCase {
  private final AuthenticationUseCase authentication;
  private final IdentityTokenStore tokens;
  private final AuthorizationVersion versions;
  private final FullPowerApplicationViewReader views;
  private final UserRepository users;
  private final ApplicationSystemRepository systems;
  private final RequestContext requests;
  private final OrganizationRepository organizations;
  private final IdentityDirectoryGateway directory;
  private final ApiOperationCatalog operations;

  /** 外部应用的角色资格来自登记授权，与管理端准入分开。 */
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

  /** 每次重新装配领域事实，撤权不等待令牌过期。 */
  @Override
  public ApplicationIdentityResult current(String header) {
    String system = tokens.system(header);
    if (RbacCatalog.SYSTEM_CODE.equals(system)) throw BusinessException.unauthorized();
    requireSystem(system);
    requests.application(system);
    Long id = authentication.requireForSystem(header, system).id();
    FullPowerApplicationViewReader.Access access = views.requireAccess(id, system);
    return views.view(id, system, versions.current(), access);
  }

  /** 只检查当前应用投影，不接收客户端自报角色。 */
  @Override
  public boolean allowed(String header, String code) {
    boolean allowed = current(header).permissions().contains(code);
    requests.permissionCheck(allowed);
    return allowed;
  }

  /** 查询身份前检查本应用实际映射，不把特定应用权限码写入领域。 */
  @Override
  public ApplicationUserResult user(String header, Long id) {
    requireRoute(header, "/auth/users/{userId}");
    if (id == null) throw new BusinessException(404, "IDENTITY_USER_NOT_FOUND", "统一身份用户不存在");
    User user =
        users
            .find(new User.Key(id))
            .orElseThrow(() -> new BusinessException(404, "IDENTITY_USER_NOT_FOUND", "统一身份用户不存在"));
    return new ApplicationUserResult(user.id().toString(), user.username(), user.name());
  }

  /** 即使业务授权已撤回，仍允许销毁有效的本应用身份。 */
  @Override
  public void logout(String header) {
    String system = tokens.system(header);
    if (RbacCatalog.SYSTEM_CODE.equals(system)) throw BusinessException.unauthorized();
    tokens.requireForSystem(header, system);
    requests.application(system);
    tokens.revoke(header);
  }

  /** 本应用通过目录鉴权后，可从可信组织根或任一有效父节点逐层查询。 */
  @Override
  public ApplicationDirectoryPage<ApplicationDepartmentResult> departments(
      String header, Long parentId, String keyword, int page, int pageSize) {
    requireRoute(header, "/auth/departments");
    Long rootId = null;
    if (parentId == null) {
      rootId = organizations.trustedRoot().map(Department.Key::value)
          .orElseThrow(BusinessException::scopeDenied);
      if (directory.department(rootId).filter(department -> department.parentId() == null).isEmpty()) {
        throw BusinessException.scopeDenied();
      }
    } else {
      requireDepartment(parentId);
    }
    return directory.departments(rootId, parentId, keyword, page, pageSize);
  }

  /** 用户目录只查目标部门直属人员，不把领域仓储改成外部协议返回类型。 */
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
    return authorities(current(header)).granted();
  }

  /** 目录与授权均限定在当前令牌的应用内。 */
  private ApplicationAuthorities authorities(ApplicationIdentityResult identity) {
    return new ApplicationAuthorities(
        identity.system(), identity.permissions(), identity.operationRoleCodes(),
        new ApplicationAuthorities.Directory() {
          /** 读取当前受众的权限目录。 */
          @Override
          public Set<String> registered(String system) {
            return operations.apiCodes(system);
          }

          /** 用本次投影补齐实际路由，是否适用角色条件由领域对象判断。 */
          @Override
          public Optional<ApplicationAuthorities.Operation> find(String system, String name) {
            return operations.find(system, name).map(operation ->
                new ApplicationAuthorities.Operation(
                    operation.requiresPermission(), operation.permissionRoles(),
                    identity.allowsRoute(operation.method(), operation.path())));
          }
        });
  }

  /** 单项查询使用同一授权对象，未知操作翻译成稳定的 HTTP 业务错误。 */
  @Override
  public boolean apiAllowed(String header, String operationId) {
    boolean allowed =
        authorities(current(header)).check(operationId).orElseThrow(
            () -> new BusinessException(404, "API_OPERATION_NOT_FOUND", "没有找到对应的API操作"));
    requests.permissionCheck(allowed);
    return allowed;
  }

  /** 真实目录和用户读取进入统一鉴权日志，授权来自当前领域投影。 */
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

  /** 管理端入口保持原规则；外部应用启停由领域目录事实决定。 */
  private void requireSystem(String code) {
    if (RbacCatalog.SYSTEM_CODE.equals(code))
      throw BusinessException.bad("INVALID_ARGUMENT", "管理端请使用管理登录接口");
    if (systems.catalog().stream()
        .noneMatch(system -> code.equals(system.code()) && system.enabled() && system.connected()))
      throw new BusinessException(403, "APPLICATION_ACCESS_DENIED", "应用未登记或未启用");
  }
}
