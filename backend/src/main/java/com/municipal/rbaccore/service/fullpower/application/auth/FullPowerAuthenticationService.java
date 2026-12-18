package com.municipal.rbaccore.service.fullpower.application.auth;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerAuthorizationSnapshotReader;
import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.AuthenticationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.auth.*;
import com.municipal.rbaccore.service.port.cache.AuthorizationVersion;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 本地账号认证及本人信息查询，逐请求获取状态和动态能力。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FullPowerAuthenticationService implements AuthenticationUseCase {
  private final MaintenanceProtection maintenance;
  private final UserRepository users;
  private final PasswordHashing passwords;
  private final IdentityTokenStore tokens;
  private final ManagementAuthorization authorization;
  private final FullPowerAuthorizationSnapshotReader snapshots;
  private final WorkbenchGateway workbench;
  private final AuthorizationRepository authorizationFacts;
  private final AuthorizationVersion versions;
  private final RequestContext requests;

  /** 同一工号或手机号定位唯一启用账号，再依当前权限判断管理准入。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public LoginResult login(LoginCommand command) {
    IdentityTokenStore.LoginAttempt login = tokens.beginLogin();
    CurrentIdentity actor = verify(command);
    if (!authorization.canEnter(actor.id())) {
      throw new BusinessException(403, "MANAGEMENT_ACCESS_DENIED", "该账号没有本权限系统的有效管理权限");
    }
    User user = active(actor.id());
    return new LoginResult(
        login.issue(user.id(), RbacCatalog.SYSTEM_CODE), snapshots.identity(user.id(), null), tokens.expiresIn());
  }

  /** 使用领域匹配和口令端口核实身份，不在凭据校验时签发应用身份。 */
  @Override
  public CurrentIdentity verify(LoginCommand command) {
    requests.actor(null, null);
    User matched =
        AuthenticationPolicy.eligibleAccount(
                users.match(new User.LoginIdentity(command.getAccount().trim())))
            .filter(user -> passwords.matches(command.getPassword(), user.passwordHash()))
            .orElseThrow(() -> new BusinessException(401, "LOGIN_FAILED", "账号或密码错误"));
    requests.actor(matched.id(), matched.username());
    return new CurrentIdentity(matched.id(), matched.username(), matched.department().id());
  }

  /** 令牌定位主体，不携带启停、部门或权限快照。 */
  @Override
  public CurrentIdentity require(String header) {
    CurrentIdentity current = requireForSystem(header, RbacCatalog.SYSTEM_CODE);
    if (!authorization.canEnter(current.id())) {
      throw new BusinessException(403, "MANAGEMENT_ACCESS_DENIED", "该账号没有有效的RBAC登录权限");
    }
    return current;
  }

  /** 领域账号状态与令牌受众分别校验，外部应用会话不能进入管理身份接口。 */
  @Override
  public CurrentIdentity requireForSystem(String header, String system) {
    User user = active(tokens.requireForSystem(header, system));
    requests.actor(user.id(), user.username());
    return new CurrentIdentity(user.id(), user.username(), user.department().id());
  }

  /** 本人接口只要求当前启用身份。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public IdentityResult me(String header) {
    return snapshots.identity(require(header).id(), versions.current());
  }

  /** 逐请求验证本人准入和角色关联，搜索、翻页与最近登录共用本次权限集合。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public WorkbenchResult workbench(String header, WorkbenchQuery query) {
    CurrentIdentity actor = require(header);
    AuthorizationFacts facts = authorizationFacts.facts(new User.Key(actor.id()))
        .orElseThrow(BusinessException::unauthorized);
    return workbench.read(actor.id(), facts.user().position(), facts.workbenchPermissionIds(), query);
  }

  /** 跨已登记应用返回本人直接有效权限及来源角色，按稳定ID排序。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public EffectivePermissionsResult myPermissions(String header) {
    return snapshots.permissionOverview(require(header).id(), versions.current());
  }

  /** 沿公共令牌存储幂等撤销会话。 */
  @Override
  public void logout(String header) {
    tokens.revoke(header);
  }

  /** 从当前事务读取启用账号。 */
  private User active(Long id) {
    return users
        .find(new User.Key(id))
        .filter(User::enabled)
        .orElseThrow(BusinessException::unauthorized);
  }

  /** 仅允许本人改密。先拒绝无效受众，取得共同根锁后重新核实当前账号及登录资格。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void changePassword(String header, ChangePasswordCommand command) {
    tokens.require(header);
    maintenance.lock();
    Long id = require(header).id();
    String previous = command.getOldPassword();
    String next = command.getNewPassword();
    User user = active(id);
    User.PasswordResult result =
        user.changePassword(
            hash -> passwords.matches(previous, hash), previous.equals(next), () -> passwords.encode(next));
    if (result == User.PasswordResult.INCORRECT) {
      throw BusinessException.bad("OLD_PASSWORD_INCORRECT", "旧密码不正确");
    }
    if (result == User.PasswordResult.UNCHANGED) {
      throw BusinessException.bad("PASSWORD_UNCHANGED", "新密码不能与旧密码相同");
    }
    users.savePassword(user);
    tokens.revokeUserAfterCommit(id);
  }
}
