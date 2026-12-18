package com.municipal.rbaccore.service.functional.auth;

import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.functional.core.PasswordChange;
import com.municipal.rbaccore.service.functional.security.FunctionalAuthorizationSnapshotReader;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.auth.ChangePasswordCommand;
import com.municipal.rbaccore.service.port.auth.EffectivePermissionsResult;
import com.municipal.rbaccore.service.port.auth.IdentityResult;
import com.municipal.rbaccore.service.port.auth.LoginCommand;
import com.municipal.rbaccore.service.port.auth.LoginResult;
import com.municipal.rbaccore.service.port.auth.WorkbenchGateway;
import com.municipal.rbaccore.service.port.auth.WorkbenchQuery;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult;
import com.municipal.rbaccore.service.port.cache.AuthorizationVersion;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import com.municipal.rbaccore.service.port.security.MaintenanceProtection;
import com.municipal.rbaccore.service.port.security.PasswordHashing;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.service.port.security.RequestContext;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 复用BCrypt、LOGIN_FAILED及Bearer外形，改接新账号和统一有效管理准入。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalAuthenticationService implements AuthenticationUseCase {
  private final MaintenanceProtection maintenance;
  private final UserJpaRepository users;
  private final FunctionalEffectivePermissionService permissions;
  private final FunctionalAuthorizationSnapshotReader snapshots;
  private final WorkbenchGateway workbench;
  private final AuthorizationVersion versions;
  private final PasswordHashing encoder;
  private final IdentityTokenStore identities;
  private final RequestContext requestContext;

  /** 两个字段定位同一用户；歧义不选第一条，不为手机号另建口令或授权。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public LoginResult login(LoginCommand command) {
    IdentityTokenStore.LoginAttempt login = identities.beginLogin();
    CurrentIdentity actor = verify(command);
    UserEntity user = users.findById(actor.id()).orElseThrow(BusinessException::unauthorized);
    if (!permissions.canEnter(user.getId())) {
      throw new BusinessException(403, "MANAGEMENT_ACCESS_DENIED", "该账号没有本权限系统的有效管理权限");
    }
    return new LoginResult(
        login.issue(user.getId(), RbacCatalog.SYSTEM_CODE), snapshots.identity(user.getId(), null), identities.expiresIn());
  }

  /** 账号凭据验证复用于外部应用入口，但不在这里授予任何应用准入。 */
  @Override
  public CurrentIdentity verify(LoginCommand command) {
    String account = command.getAccount();
    String password = command.getPassword();
    requestContext.actor(null, null);
    List<UserEntity> matches = users.findByUsernameOrPhone(account.trim(), account.trim());
    UserEntity user = matches.size() == 1 ? matches.getFirst() : null;
    if (user == null || !user.isEnabled() || !encoder.matches(password, user.getPasswordHash())) {
      throw new BusinessException(401, "LOGIN_FAILED", "账号或密码错误");
    }
    requestContext.actor(user.getId(), user.getUsername());
    return new CurrentIdentity(user.getId(), user.getUsername(), user.getDepartment().getId());
  }

  /** 每次请求重新读取账号有效性，角色撤回不能借旧身份继续管理。 */
  public CurrentIdentity require(String header) {
    CurrentIdentity current = requireForSystem(header, RbacCatalog.SYSTEM_CODE);
    if (!permissions.canEnter(current.id())) {
      throw new BusinessException(403, "MANAGEMENT_ACCESS_DENIED", "该账号没有有效的RBAC登录权限");
    }
    return current;
  }

  /** 应用受众和最新启用状态均须成立，不沿用其他系统的会话。 */
  @Override
  public CurrentIdentity requireForSystem(String header, String system) {
    UserEntity user =
        users
            .findById(identities.requireForSystem(header, system))
            .filter(UserEntity::isEnabled)
            .orElseThrow(BusinessException::unauthorized);
    requestContext.actor(user.getId(), user.getUsername());
    return new CurrentIdentity(user.getId(), user.getUsername(), user.getDepartment().getId());
  }

  /** 本人身份不额外要求人员查询权限。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public IdentityResult me(String header) {
    CurrentIdentity current = require(header);
    return snapshots.identity(current.id(), versions.current());
  }

  /** 逐请求验证本人准入和角色关联，搜索、翻页与最近登录共用本次权限集合。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public WorkbenchResult workbench(String header, WorkbenchQuery query) {
    CurrentIdentity actor = require(header);
    UserEntity user = users.findById(actor.id()).orElseThrow(BusinessException::unauthorized);
    Set<Long> ids = permissions.activeRoleSources(user).values().stream()
        .flatMap(Set::stream).flatMap(role -> role.getPermissions().stream())
        .map(PermissionEntity::getId).collect(Collectors.toUnmodifiableSet());
    return workbench.read(actor.id(), user.getPosition(), ids, query);
  }

  /** 跨已登记应用返回直接有效权限及来源角色，不补入未实际授予的祖先。 */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public EffectivePermissionsResult myPermissions(String header) {
    CurrentIdentity current = require(header);
    return snapshots.permissions(current.id(), versions.current());
  }

  /** 保留既有退出端点行为，不创建新的认证流程。 */
  public void logout(String header) {
    identities.revoke(header);
  }

  /** 仅允许本人改密。先拒绝无效受众，取得共同根锁后重新核实当前账号及登录资格。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void changePassword(String header, ChangePasswordCommand command) {
    identities.require(header);
    maintenance.lock();
    Long id = require(header).id();
    String previous = command.getOldPassword();
    String next = command.getNewPassword();
    UserEntity user = users.findById(id).orElseThrow(BusinessException::unauthorized);
    PasswordChange decision =
        PasswordChange.decide(encoder.matches(previous, user.getPasswordHash()), previous.equals(next));
    if (decision == PasswordChange.INCORRECT) {
      throw BusinessException.bad("OLD_PASSWORD_INCORRECT", "旧密码不正确");
    }
    if (decision == PasswordChange.UNCHANGED) {
      throw BusinessException.bad("PASSWORD_UNCHANGED", "新密码不能与旧密码相同");
    }
    user.changePasswordHash(encoder.encode(next));
    users.save(user);
    identities.revokeUserAfterCommit(id);
  }
}
