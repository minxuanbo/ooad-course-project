package com.municipal.rbaccore.service.ddd.application.onboarding;

import com.municipal.rbaccore.service.ddd.application.support.DddWrite;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationOnboarding;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.ddd.domain.repository.OnboardingRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.onboarding.*;
import com.municipal.rbaccore.service.port.resource.*;
import com.municipal.rbaccore.service.port.security.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** DDD用例编排领域接入聚合、领域仓储和技术端口，不了解JPA。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class DddOnboardingService implements OnboardingUseCase {
  private final OnboardingRepository repository;
  private final ManagementAccessUseCase access;
  private final UserRepository users;
  private final ManagementAuthorization authorization;
  private final DddWrite writes;
  private final OnboardingCodec codec;
  private final OpenApiReader reader;
  private final IdentityProtocolProbe probe;

  /** 当前API、可信根和有效五级资格分别检查，不接受页面传来的管理员标记。 */
  @Override
  public void checkTarget(String header, Long id) {
    requireAdministrator(access.require(header));
    if (id != null) {
      requireExternal(
          repository.findSystem(new ApplicationOnboarding.Key(id))
              .orElseThrow(BusinessException::scopeDenied));
    }
  }

  /** RR快照的指纹不缓存授权，仅防止旧草稿覆盖当前配置。 */
  @Override
  public OnboardingSnapshot snapshot(String header, Long id) {
    requireAdministrator(access.require(header));
    return view(select(id));
  }

  /** 技术端口只解析文档，范围和资格由当前策略负责。 */
  @Override
  public List<OnboardingPlan.Operation> preview(String header, Long id, String document) {
    checkTarget(header, id);
    return reader.read(document);
  }

  /** 聚合校验与当前真实协议探测分开，草稿不被假定为已生效。 */
  @Override
  public OnboardingReport check(
      String header, Long id, OnboardingPlan plan, String account, String password) {
    requireAdministrator(access.require(header));
    ApplicationOnboarding current = select(id);
    match(current, plan);
    List<String> errors = current.problems(configuration(plan), true);
    List<OnboardingReport.Check> checks =
        List.of(new OnboardingReport.Check("TEST_ACCOUNT", "PENDING", "未填写诊断账号，仅检查配置", null));
    if (errors.isEmpty() && account != null && !account.isBlank()) {
      checks = probe.run(current.application().code(), account, password);
      if (!current.application().enabled() || !current.application().connected())
        checks =
            checks.stream()
                .map(
                    check ->
                        check.httpStatus() != null && check.httpStatus() == 403
                            ? new OnboardingReport.Check(
                                check.code(),
                                "PENDING",
                                "当前应用未启用。启用后可重新诊断。",
                                check.httpStatus())
                            : check)
                .toList();
    }
    return new OnboardingReport(errors.isEmpty(), errors, checks);
  }

  /** 明确选择保存配置或同时启用，两种写操作均在根锁后重鉴权。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public OnboardingSnapshot save(String header, Long id, OnboardingPlan plan, boolean activate) {
    return publish(header, id, plan, activate, true);
  }

  /** 保留原发布请求的两项确认校验。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public OnboardingSnapshot complete(
      String header,
      Long id,
      OnboardingPlan plan,
      boolean businessConfirmed,
      boolean revocationConfirmed) {
    return publish(header, id, plan, true, businessConfirmed && revocationConfirmed);
  }

  /** 锁后用同一配置真值比较指纹和角色差集，领域聚合通过后保存差量。 */
  private OnboardingSnapshot publish(
      String header, Long id, OnboardingPlan plan, boolean activate, boolean confirmed) {
    return writes.globalAsActor(
        header,
        actor -> {
          requireAdministrator(actor);
          ApplicationOnboarding current = select(id);
          match(current, plan);
          ApplicationOnboarding.Configuration desired = configuration(plan);
          if (!confirmed) {
            throw BusinessException.bad("ONBOARDING_CONFIRMATION_REQUIRED", "旧发布请求缺少确认");
          }
          ApplicationOnboarding updated = current.configure(desired, activate);
          if (grantsChanged(current.configuration(), desired)
              && !authorization.allows(actor.id(), "PUT", "/api/roles/{id}/permissions"))
            throw BusinessException.forbidden();
          repository.save(updated);
          return view(select(id));
        });
  }

  /** 直接按领域账号的有效基础角色检查五级，避免为校验构造本人展示结果。 */
  private void requireAdministrator(CurrentIdentity actor) {
    User user = users.find(new User.Key(actor.id()))
        .filter(User::enabled)
        .orElseThrow(BusinessException::unauthorized);
    if (user.level() != Role.ADMIN_LEVEL) throw BusinessException.scopeDenied();
  }

  /** RBAC自身通过既有资源页维护，外部向导不改变管理端协议。 */
  private ApplicationOnboarding select(Long id) {
    ApplicationOnboarding value =
        repository
            .find(new ApplicationOnboarding.Key(id))
            .orElseThrow(BusinessException::scopeDenied);
    requireExternal(value.application());
    return value;
  }

  /** 预检与实际用例都保留RBAC自身目录的维护边界。 */
  private void requireExternal(ApplicationSystem system) {
    if (system.isRbac())
      throw new BusinessException(409, "ONBOARDING_RBAC_RESERVED", "RBAC自身请在资源与API中维护");
  }

  /** 比较完整当前配置，不使用客户端自报的检查通过状态。 */
  private void match(ApplicationOnboarding current, OnboardingPlan desired) {
    if (!view(current).plan().baseFingerprint().equals(desired.baseFingerprint()))
      throw new BusinessException(409, "ONBOARDING_STALE", "配置已变化，请重新读取应用配置");
  }

  /** 角色权限只比较当前应用子集，其他应用不进入替换请求。 */
  private boolean grantsChanged(
      ApplicationOnboarding.Configuration current, ApplicationOnboarding.Configuration desired) {
    Map<Long, Set<String>> grants = new HashMap<>();
    for (ApplicationOnboarding.Grant grant : current.roleGrants())
      grants.put(grant.roleId(), Set.copyOf(grant.permissionCodes()));
    return desired.roleGrants().stream()
        .anyMatch(grant -> !Set.copyOf(grant.permissionCodes()).equals(grants.get(grant.roleId())));
  }

  /** 协议与领域嵌套类型不同，明确组装，不为映射工具引入领域到port依赖。 */
  private ApplicationOnboarding.Configuration configuration(OnboardingPlan plan) {
    return new ApplicationOnboarding.Configuration(
        plan.entryUrl(),
        plan.loginPermissionCode(),
        plan.apis().stream()
            .map(
                value ->
                    new ApplicationOnboarding.Api(value.method(), value.path(), value.enabled()))
            .toList(),
        plan.permissions().stream()
            .map(
                value ->
                    new ApplicationOnboarding.Permission(
                        value.code(),
                        value.name(),
                        Permission.Type.valueOf(value.type()),
                        value.parentCode(),
                        value.enabled(),
                        value.apiKeys()))
            .toList(),
        plan.operations().stream()
            .map(
                value ->
                    new ApplicationOnboarding.Operation(
                        value.operationId(),
                        value.method(),
                        value.path(),
                        value.requiresPermission(),
                        value.permissionRoles()))
            .toList(),
        plan.roleGrants().stream()
            .map(value -> new ApplicationOnboarding.Grant(value.roleId(), value.permissionCodes()))
            .toList());
  }

  /** 领域事实到共享读模型的投影，不把实体或领域集合直接交给Controller。 */
  private OnboardingSnapshot view(ApplicationOnboarding state) {
    ApplicationOnboarding.Configuration source = state.configuration();
    OnboardingPlan plan =
        new OnboardingPlan(
            "",
            source.entryUrl(),
            source.loginPermissionCode(),
            source.apis().stream()
                .map(value -> new OnboardingPlan.Api(value.method(), value.path(), value.enabled()))
                .toList(),
            source.permissions().stream()
                .map(
                    value ->
                        new OnboardingPlan.Permission(
                            value.code(),
                            value.name(),
                            value.type().name(),
                            value.parentCode(),
                            value.enabled(),
                            value.apiKeys()))
                .toList(),
            source.operations().stream()
                .map(
                    value ->
                        new OnboardingPlan.Operation(
                            value.operationId(),
                            value.method(),
                            value.path(),
                            value.requiresPermission(),
                            value.permissionRoles()))
                .toList(),
            source.roleGrants().stream()
                .map(value -> new OnboardingPlan.Grant(value.roleId(), value.permissionCodes()))
                .toList());
    SystemResult system = new SystemResult();
    system.setId(state.application().id());
    system.setCode(state.application().code());
    system.setName(state.application().name());
    system.setEnabled(state.application().enabled());
    system.setConnectionStatus(
        ConnectionStatus.valueOf(state.application().connectionStatus().name()));
    List<String> facts =
        new ArrayList<>(
            List.of(
                state.application().id().toString(),
                state.application().code(),
                state.application().name(),
                Boolean.toString(state.application().enabled()),
                state.application().connectionStatus().name()));
    for (ApplicationOnboarding.RoleOption role : state.roles())
      facts.addAll(
          List.of(
              role.id().toString(),
              role.code(),
              role.name(),
              role.type(),
              Boolean.toString(role.enabled())));
    return new OnboardingSnapshot(
        system,
        plan.withFingerprint(codec.fingerprint(plan, facts)),
        state.roles().stream()
            .map(
                value ->
                    new OnboardingSnapshot.RoleOption(
                        value.id(), value.code(), value.name(), value.type(), value.enabled()))
            .toList());
  }
}
