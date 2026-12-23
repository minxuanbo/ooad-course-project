package com.municipal.rbaccore.service.ddd.application.configuration;

import com.municipal.rbaccore.service.ddd.application.support.DddWrite;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationConfiguration;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.Permission;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.ddd.domain.repository.ApplicationConfigurationRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.configuration.*;
import com.municipal.rbaccore.service.port.resource.*;
import com.municipal.rbaccore.service.port.security.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** DDD用例编排领域应用配置对象、领域仓储和技术端口，不了解JPA。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class DddApplicationConfigurationService implements ApplicationConfigurationUseCase {
  private final ApplicationConfigurationRepository repository;
  private final ManagementAccessUseCase access;
  private final UserRepository users;
  private final ManagementAuthorization authorization;
  private final DddWrite writes;
  private final ApplicationConfigurationCodec codec;
  private final OpenApiReader reader;

  /** 当前API、可信根和有效五级资格分别检查，不接受页面传来的管理员标记。 */
  @Override
  public void checkTarget(String header, Long id) {
    requireAdministrator(access.require(header));
    if (id != null) {
      requireExternal(
          repository.findSystem(new ApplicationSystem.Key(id))
              .orElseThrow(BusinessException::scopeDenied));
    }
  }

  /** RR快照的指纹不缓存授权，仅防止旧草稿覆盖当前配置。 */
  @Override
  public ApplicationConfigurationSnapshot snapshot(String header, Long id) {
    requireAdministrator(access.require(header));
    return view(select(id));
  }

  /** 技术端口只解析文档，范围和资格由当前策略负责。 */
  @Override
  public List<ApplicationConfigurationPlan.Api> preview(String header, Long id, String document) {
    checkTarget(header, id);
    return reader.read(document);
  }

  /** 只保存配置，锁后复核应用、权限、指纹及角色授权变化。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ApplicationConfigurationSnapshot save(String header, Long id, ApplicationConfigurationPlan plan) {
    return writes.globalAsActor(
        header,
        actor -> {
          requireAdministrator(actor);
          ApplicationConfiguration current = select(id);
          match(current, plan);
          ApplicationConfiguration.Configuration desired = configuration(plan);
          ApplicationConfiguration updated = current.configure(desired);
          if (current.changesGrants(desired)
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

  /** RBAC自身通过既有资源页维护，外部应用配置页不改变管理端协议。 */
  private ApplicationConfiguration select(Long id) {
    ApplicationConfiguration value =
        repository
            .find(new ApplicationSystem.Key(id))
            .orElseThrow(BusinessException::scopeDenied);
    requireExternal(value.application());
    return value;
  }

  /** 预检与实际用例都保留RBAC自身目录的维护边界。 */
  private void requireExternal(ApplicationSystem system) {
    if (system.isRbac())
      throw new BusinessException(409, "APPLICATION_CONFIGURATION_RBAC_RESERVED", "RBAC自身请在资源与API中维护");
  }

  /** 比较完整当前配置，不使用客户端自报的检查通过状态。 */
  private void match(ApplicationConfiguration current, ApplicationConfigurationPlan desired) {
    if (!view(current).plan().baseFingerprint().equals(desired.baseFingerprint()))
      throw new BusinessException(409, "APPLICATION_CONFIGURATION_STALE", "配置已变化，请重新读取应用配置");
  }

  /** 协议与领域嵌套类型不同，明确组装，不为映射工具引入领域到port依赖。 */
  private ApplicationConfiguration.Configuration configuration(ApplicationConfigurationPlan plan) {
    return new ApplicationConfiguration.Configuration(
        plan.entryUrl(),
        plan.loginPermissionCode(),
        plan.apis().stream()
            .map(
                value ->
                    new ApplicationConfiguration.Api(value.method(), value.path(), value.enabled()))
            .toList(),
        plan.permissions().stream()
            .map(
                value ->
                    new ApplicationConfiguration.Permission(
                        value.code(),
                        value.name(),
                        Permission.Type.valueOf(value.type()),
                        value.parentCode(),
                        value.enabled(),
                        value.apiKeys()))
            .toList(),
        plan.roleGrants().stream()
            .map(value -> new ApplicationConfiguration.Grant(value.roleId(), value.permissionCodes()))
            .toList());
  }

  /** 领域事实到共享读模型的投影，不把实体或领域集合直接交给Controller。 */
  private ApplicationConfigurationSnapshot view(ApplicationConfiguration state) {
    ApplicationConfiguration.Configuration source = state.configuration();
    ApplicationConfigurationPlan plan =
        new ApplicationConfigurationPlan(
            "",
            source.entryUrl(),
            source.loginPermissionCode(),
            source.apis().stream()
                .map(value -> new ApplicationConfigurationPlan.Api(value.method(), value.path(), value.enabled()))
                .toList(),
            source.permissions().stream()
                .map(
                    value ->
                        new ApplicationConfigurationPlan.Permission(
                            value.code(),
                            value.name(),
                            value.type().name(),
                            value.parentCode(),
                            value.enabled(),
                            value.apiKeys()))
                .toList(),
            source.roleGrants().stream()
                .map(value -> new ApplicationConfigurationPlan.Grant(value.roleId(), value.permissionCodes()))
                .toList());
    SystemResult system = new SystemResult();
    system.setId(state.application().id());
    system.setCode(state.application().code());
    system.setName(state.application().name());
    system.setEnabled(state.application().enabled());
    system.setEntryUrl(source.entryUrl());
    List<String> facts =
        new ArrayList<>(
            List.of(
                state.application().id().toString(),
                state.application().code(),
                state.application().name(),
                Boolean.toString(state.application().enabled())));
    for (ApplicationConfiguration.RoleOption role : state.roles())
      facts.addAll(
          List.of(
              role.id().toString(),
              role.code(),
              role.name(),
              role.type(),
              Boolean.toString(role.enabled())));
    return new ApplicationConfigurationSnapshot(
        system,
        plan.withFingerprint(codec.fingerprint(plan, facts)),
        state.roles().stream()
            .map(
                value ->
                    new ApplicationConfigurationSnapshot.RoleOption(
                        value.id(), value.code(), value.name(), value.type(), value.enabled()))
            .toList());
  }
}
