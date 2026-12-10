package com.municipal.rbaccore.service.functional.onboarding;

import com.municipal.rbaccore.infrastructure.onboarding.OperationMetadataJson;
import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.functional.core.OnboardingDecision;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.onboarding.*;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.*;

/** 接入外壳读取草稿与实际配置，执行校验、根锁、持久化及可选诊断。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class FunctionalOnboardingService implements OnboardingUseCase {

  private final ApplicationSystemJpaRepository systems;
  private final PermissionJpaRepository permissions;
  private final ApiResourceJpaRepository apis;
  private final RoleJpaRepository roles;
  private final ApplicationProfileJpaRepository profiles;
  private final ApiOperationJpaRepository operations;
  private final OperationMetadataJson json;

  private final FunctionalGlobalManagementAccess access;
  private final FunctionalPersonnelAuthority authority;
  private final ManagementAuthorization authorization;
  private final OnboardingCodec codec;
  private final OpenApiReader reader;
  private final IdentityProtocolProbe probe;

  /** 当前操作实际API、可信根与有效五级都必须成立。 */
  @Override
  public void checkTarget(String header, Long id) {
    requireAdministrator(access.require(header));
    if (id != null) select(id);
  }

  /** 快照在同一RR事务内，指纹覆盖将要维护的完整配置。 */
  @Override
  public OnboardingSnapshot snapshot(String header, Long id) {
    requireAdministrator(access.require(header));
    return current(select(id));
  }

  /** 规范解析为只读预览，不修改角色。 */
  @Override
  public List<OnboardingPlan.Operation> preview(String header, Long id, String document) {
    checkTarget(header, id);
    return reader.read(document);
  }

  /** 自动检查是当前配置的真实协议探测，未发布草稿不伪装成生效。 */
  @Override
  public OnboardingReport check(
      String header, Long id, OnboardingPlan desired, String account, String password) {
    requireAdministrator(access.require(header));
    ApplicationSystemEntity system = select(id);
    OnboardingSnapshot current = current(system);
    match(current.plan(), desired);
    List<String> errors = OnboardingDecision.problems(current.plan(), desired, current.roles(), true);
    List<OnboardingReport.Check> checks =
        List.of(new OnboardingReport.Check("TEST_ACCOUNT", "PENDING", "未填写诊断账号，仅检查配置", null));
    if (errors.isEmpty() && account != null && !account.isBlank()) {
      checks = probe.run(system.getCode(), account, password);
      if (!system.isEnabled() || system.getConnectionStatus() == ConnectionStatus.PENDING)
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
  public OnboardingSnapshot save(String header, Long id, OnboardingPlan desired, boolean activate) {
    return publish(header, id, desired, activate, true);
  }

  /** 保留原发布请求的两项确认校验。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public OnboardingSnapshot complete(
      String header,
      Long id,
      OnboardingPlan desired,
      boolean businessConfirmed,
      boolean revocationConfirmed) {
    return publish(header, id, desired, true, businessConfirmed && revocationConfirmed);
  }

  /** 根锁内重验身份、指纹和关联，角色实际增删另查角色选权权限。 */
  private OnboardingSnapshot publish(
      String header, Long id, OnboardingPlan desired, boolean activate, boolean confirmed) {
    try {
      return access.writeAsActor(
          header,
          actor -> {
            requireAdministrator(actor);
            ApplicationSystemEntity system = select(id);
            OnboardingSnapshot before = current(system);
            match(before.plan(), desired);
            if (!confirmed) {
              throw BusinessException.bad("ONBOARDING_CONFIRMATION_REQUIRED", "旧发布请求缺少确认");
            }
            List<String> errors = OnboardingDecision.problems(before.plan(), desired, before.roles(), activate);
            if (!errors.isEmpty())
              throw BusinessException.bad("ONBOARDING_INVALID", String.join("；", errors));
            if (OnboardingDecision.changesGrants(before.plan().roleGrants(), desired.roleGrants())
                && !authorization.allows(actor.id(), "PUT", "/api/roles/{id}/permissions"))
              throw BusinessException.forbidden();
            persist(system, desired, activate);
            return current(system);
          });
    } catch (DataAccessException | TransactionException exception) {
      throw new BusinessException(409, "DATA_CONFLICT", "接入配置保存冲突，请刷新重试");
    }
  }

  /** 接入维护要求当前有效五级，使用最近一次门禁校验得到的账号。 */
  private void requireAdministrator(CurrentIdentity actor) {
    if (authority.level(actor) != 5) throw BusinessException.scopeDenied();
  }

  /** 当前应用及系统角色是事实，不接受客户端自报管理员标记。 */
  private ApplicationSystemEntity select(Long id) {
    ApplicationSystemEntity system =
        systems.findById(id).orElseThrow(BusinessException::scopeDenied);
    if (system.getCode().equals("rbac"))
      throw new BusinessException(409, "ONBOARDING_RBAC_RESERVED", "RBAC自身请在资源与API中维护");
    return system;
  }

  /** 内容指纹不缓存权限，只阻止旧草稿覆盖别人刚保存的配置。 */
  private void match(OnboardingPlan current, OnboardingPlan desired) {
    if (!current.baseFingerprint().equals(desired.baseFingerprint()))
      throw new BusinessException(409, "ONBOARDING_STALE", "配置已变化，请重新读取应用配置");
  }

  /** 支持目录启用在根锁内复用已有检查，检查对象以已保存配置为准。 */
  @Transactional(propagation = Propagation.MANDATORY)
  public void requireReady(ApplicationSystemEntity system) {
    OnboardingSnapshot saved = current(system);
    List<String> errors = OnboardingDecision.problems(saved.plan(), saved.plan(), saved.roles(), true);
    if (!errors.isEmpty())
      throw BusinessException.bad("ONBOARDING_INVALID", String.join("；", errors));
  }

  /** 一次读取本应用完整配置，角色集合只表达权限定义，不附带人员。 */
  private OnboardingSnapshot current(ApplicationSystemEntity system) {

    List<ApiResourceEntity> apiRows = apis.findBySystemIdOrderByIdAsc(system.getId());
    List<PermissionEntity> permissionRows = permissions.findBySystemIdOrderByIdAsc(system.getId());
    List<RoleEntity> roleRows = roles.findAll(Sort.by("id"));
    ApplicationProfileEntity profile = profiles.findById(system.getId()).orElse(null);
    List<OnboardingPlan.Api> apiValues =
        apiRows.stream()
            .map(
                row ->
                    new OnboardingPlan.Api(
                        row.getHttpMethod(), row.getPathTemplate(), row.isEnabled()))
            .sorted(Comparator.comparing(OnboardingPlan.Api::key))
            .toList();
    List<OnboardingPlan.Permission> permissionValues =
        permissionRows.stream()
            .map(
                row ->
                    new OnboardingPlan.Permission(
                        row.getCode(),
                        row.getName(),
                        row.getType().name(),
                        row.getParent() == null ? null : row.getParent().getCode(),
                        row.isEnabled(),
                        row.getApis().stream()
                            .map(api -> api.getHttpMethod() + " " + api.getPathTemplate())
                            .sorted()
                            .toList()))
            .sorted(Comparator.comparing(OnboardingPlan.Permission::code))
            .toList();
    List<OnboardingPlan.Operation> operationValues =
        operations.findBySystemIdOrderByIdOperationIdAsc(system.getId()).stream()
            .map(
                row ->
                    new OnboardingPlan.Operation(
                        row.getId().getOperationId(),
                        row.getHttpMethod(),
                        row.getPathTemplate(),
                        row.isRequiresPermission(),
                        json.read(row.getPermissionRoles()).stream().sorted().toList()))
            .toList();
    List<OnboardingPlan.Grant> grants =
        roleRows.stream()
            .map(
                row ->
                    new OnboardingPlan.Grant(
                        row.getId(),
                        row.getPermissions().stream()
                            .filter(
                                permission -> permission.getSystem().getId().equals(system.getId()))
                            .map(PermissionEntity::getCode)
                            .sorted()
                            .toList()))
            .toList();

    OnboardingPlan plan =
        new OnboardingPlan(
            "",
            profile == null ? null : profile.getEntryUrl(),
            profile == null ? null : profile.getLoginPermissionCode(),
            apiValues,
            permissionValues,
            operationValues,
            grants);
    SystemResult view = cn.edu.xmu.clonefactory.util.CloneFactory.copy(new SystemResult(), system);
    view.setEnabled(system.isEnabled());
    List<String> facts =
        new ArrayList<>(
            List.of(
                system.getId().toString(),
                system.getCode(),
                system.getName(),
                Boolean.toString(system.isEnabled()),
                system.getConnectionStatus().name()));
    for (RoleEntity role : roleRows)
      facts.addAll(
          List.of(
              role.getId().toString(),
              role.getCode(),
              role.getName(),
              role.getType().name(),
              Boolean.toString(role.isEnabled())));
    return new OnboardingSnapshot(
        view,
        plan.withFingerprint(codec.fingerprint(plan, facts)),
        roleRows.stream()
            .map(
                row ->
                    new OnboardingSnapshot.RoleOption(
                        row.getId(),
                        row.getCode(),
                        row.getName(),
                        row.getType().name(),
                        row.isEnabled()))
            .toList());
  }

  /** 写入只做差量，其他应用的权限和所有人员角色保持原样。 */
  private void persist(ApplicationSystemEntity system, OnboardingPlan desired, boolean activate) {

    Map<String, ApiResourceEntity> apiRows = new LinkedHashMap<>();
    for (ApiResourceEntity row : apis.findBySystemIdOrderByIdAsc(system.getId()))
      apiRows.put(row.getHttpMethod() + " " + row.getPathTemplate(), row);
    for (OnboardingPlan.Api value : desired.apis()) {
      ApiResourceEntity row = apiRows.get(value.key());
      if (row == null) {
        row = new ApiResourceEntity(system, value.method(), value.path());
        apiRows.put(value.key(), row);
      }
      row.setEnabled(value.enabled());
      apis.save(row);
    }
    Map<String, PermissionEntity> permissionRows = new LinkedHashMap<>();
    for (PermissionEntity row : permissions.findBySystemIdOrderByIdAsc(system.getId())) {
      row.moveTo(null);
      permissionRows.put(row.getCode(), row);
    }
    for (OnboardingPlan.Permission value : desired.permissions()) {
      PermissionEntity row = permissionRows.get(value.code());
      if (row == null) {
        row =
            new PermissionEntity(
                system, value.code(), value.name(), PermissionType.valueOf(value.type()));
        permissionRows.put(value.code(), row);
      }
      row.rename(value.name());
      row.changeType(PermissionType.valueOf(value.type()));
      row.setEnabled(value.enabled());
      permissions.save(row);
    }
    for (OnboardingPlan.Permission value : desired.permissions()) {
      PermissionEntity row = permissionRows.get(value.code());
      row.moveTo(
          value.parentCode() == null || value.parentCode().isBlank()
              ? null
              : permissionRows.get(value.parentCode()));
      Set<ApiResourceEntity> desiredApis =
          value.apiKeys().stream().map(apiRows::get).collect(java.util.stream.Collectors.toSet());
      for (ApiResourceEntity old : new ArrayList<>(row.getApis()))
        if (!desiredApis.contains(old)) row.unmapApi(old);
      for (ApiResourceEntity selected : desiredApis)
        if (!row.getApis().contains(selected)) row.mapApi(selected);
      permissions.save(row);
    }
    for (OnboardingPlan.Grant grant : desired.roleGrants()) {
      RoleEntity row = roles.findById(grant.roleId()).orElseThrow();
      Set<PermissionEntity> selected =
          grant.permissionCodes().stream()
              .map(permissionRows::get)
              .collect(java.util.stream.Collectors.toSet());
      for (PermissionEntity old : new ArrayList<>(row.getPermissions()))
        if (old.getSystem().getId().equals(system.getId()) && !selected.contains(old))
          row.revokePermission(old);
      for (PermissionEntity permission : selected)
        if (!row.getPermissions().contains(permission)) row.grantPermission(permission);
      roles.save(row);
    }
    Set<String> ids =
        desired.operations().stream()
            .map(OnboardingPlan.Operation::operationId)
            .collect(java.util.stream.Collectors.toSet());
    List<ApiOperationEntity> removed =
        operations.findBySystemIdOrderByIdOperationIdAsc(system.getId()).stream()
            .filter(row -> !ids.contains(row.getId().getOperationId()))
            .toList();
    operations.deleteAll(removed);
    for (OnboardingPlan.Operation value : desired.operations())
      operations.save(
          new ApiOperationEntity(
              system,
              value.operationId(),
              value.method(),
              value.path(),
              value.requiresPermission(),
              json.write(value.permissionRoles())));
    ApplicationProfileEntity profile =
        profiles
            .findById(system.getId())
            .orElseGet(() -> new ApplicationProfileEntity(system, null, null));
    profile.revise(
        desired.entryUrl() == null || desired.entryUrl().isBlank() ? null : desired.entryUrl(),
        desired.loginPermissionCode());
    profiles.save(profile);
    if (activate) {
      system.setEnabled(true);
      system.setConnectionStatus(ConnectionStatus.CONNECTED);
    }
    systems.saveAndFlush(system);
  }
}
