package com.municipal.rbaccore.service.functional.configuration;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.functional.core.ApplicationConfigurationDecision;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.configuration.*;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.*;

/** 在根锁内读取最新应用配置，调用纯函数校验草稿并保存目录和角色授权变更。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class FunctionalApplicationConfigurationService implements ApplicationConfigurationUseCase {

  private final ApplicationSystemJpaRepository systems;
  private final PermissionJpaRepository permissions;
  private final ApiResourceJpaRepository apis;
  private final RoleJpaRepository roles;
  private final ApplicationProfileJpaRepository profiles;

  private final FunctionalGlobalManagementAccess access;
  private final FunctionalPersonnelAuthority authority;
  private final ManagementAuthorization authorization;
  private final ApplicationConfigurationCodec codec;
  private final OpenApiReader reader;

  /** 当前操作实际API、可信根与有效五级都必须成立。 */
  @Override
  public void checkTarget(String header, Long id) {
    requireAdministrator(access.require(header));
    if (id != null) select(id);
  }

  /** 快照在同一RR事务内，指纹覆盖将要维护的完整配置。 */
  @Override
  public ApplicationConfigurationSnapshot snapshot(String header, Long id) {
    requireAdministrator(access.require(header));
    return current(select(id));
  }

  /** 规范解析为只读预览，不修改角色。 */
  @Override
  public List<ApplicationConfigurationPlan.Api> preview(String header, Long id, String document) {
    checkTarget(header, id);
    return reader.read(document);
  }

  /** 只保存配置，锁后复核应用、权限、指纹及角色授权变化。 */
  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ApplicationConfigurationSnapshot save(String header, Long id, ApplicationConfigurationPlan desired) {
    try {
      return access.writeAsActor(
          header,
          actor -> {
            requireAdministrator(actor);
            ApplicationSystemEntity system = select(id);
            Catalog catalog = load(system);
            ApplicationConfigurationSnapshot before = project(system, catalog);
            ApplicationConfigurationDecision.Decision decision =
                ApplicationConfigurationDecision.decide(before.plan(), desired, before.roles());
            switch (decision) {
              case ApplicationConfigurationDecision.Stale stale ->
                  throw new BusinessException(409, "APPLICATION_CONFIGURATION_STALE", "配置已变化，请重新读取应用配置");
              case ApplicationConfigurationDecision.Invalid invalid ->
                  throw BusinessException.bad("APPLICATION_CONFIGURATION_INVALID", String.join("；", invalid.errors()));
              case ApplicationConfigurationDecision.Changes changes -> {
                if (!changes.grants().isEmpty()
                    && !authorization.allows(actor.id(), "PUT", "/api/roles/{id}/permissions")) {
                  throw BusinessException.forbidden();
                }
                persist(system, changes, catalog);
              }
            }
            return current(system);
          });
    } catch (DataAccessException | TransactionException exception) {
      throw new BusinessException(409, "DATA_CONFLICT", "应用配置保存冲突，请刷新重试");
    }
  }

  /** 使用本次鉴权得到的账号，确认其有效管理级别为五级。 */
  private void requireAdministrator(CurrentIdentity actor) {
    if (authority.level(actor) != 5) throw BusinessException.scopeDenied();
  }

  /** 当前应用及系统角色是事实，不接受客户端自报管理员标记。 */
  private ApplicationSystemEntity select(Long id) {
    ApplicationSystemEntity system =
        systems.findById(id).orElseThrow(BusinessException::scopeDenied);
    if (system.getCode().equals("rbac"))
      throw new BusinessException(409, "APPLICATION_CONFIGURATION_RBAC_RESERVED", "RBAC自身请在资源与API中维护");
    return system;
  }

  /** 启用应用前在根锁内复核已保存的配置。 */
  @Transactional(propagation = Propagation.MANDATORY)
  public void requireReady(ApplicationSystemEntity system) {
    ApplicationConfigurationSnapshot saved = current(system);
    List<String> errors = ApplicationConfigurationDecision.problems(saved.plan(), saved.plan(), saved.roles());
    if (!errors.isEmpty())
      throw BusinessException.bad("APPLICATION_CONFIGURATION_INVALID", String.join("；", errors));
  }

  /** 一次读取本应用完整配置，角色集合只表达权限定义，不附带人员。 */
  private ApplicationConfigurationSnapshot current(ApplicationSystemEntity system) {
    return project(system, load(system));
  }

  /** 仅限当前事务复用的托管行，不能传入纯函数或跨事务缓存。 */
  private record Catalog(List<ApiResourceEntity> apis, List<PermissionEntity> permissions,
                         List<RoleEntity> roles, ApplicationProfileEntity profile) {}

  /** 读取指纹所需的目录，保存时复用本次读取的实体。 */
  private Catalog load(ApplicationSystemEntity system) {
    Long id = system.getId();
    return new Catalog(apis.findBySystemIdOrderByIdAsc(id), permissions.findBySystemIdOrderByIdAsc(id),
        roles.findAll(Sort.by("id")), profiles.findById(id).orElse(null));
  }

  /** 只把协议值送往核心，指纹同时覆盖应用和角色状态。 */
  private ApplicationConfigurationSnapshot project(ApplicationSystemEntity system, Catalog catalog) {
    List<ApiResourceEntity> apiRows = catalog.apis();
    List<PermissionEntity> permissionRows = catalog.permissions();
    List<RoleEntity> roleRows = catalog.roles();
    ApplicationProfileEntity profile = catalog.profile();
    List<ApplicationConfigurationPlan.Api> apiValues =
        apiRows.stream()
            .map(
                row ->
                    new ApplicationConfigurationPlan.Api(
                        row.getHttpMethod(), row.getPathTemplate(), row.isEnabled()))
            .sorted(Comparator.comparing(ApplicationConfigurationPlan.Api::key))
            .toList();
    List<ApplicationConfigurationPlan.Permission> permissionValues =
        permissionRows.stream()
            .map(
                row ->
                    new ApplicationConfigurationPlan.Permission(
                        row.getCode(),
                        row.getName(),
                        row.getType().name(),
                        row.getParent() == null ? null : row.getParent().getCode(),
                        row.isEnabled(),
                        row.getApis().stream()
                            .map(api -> api.getHttpMethod() + " " + api.getPathTemplate())
                            .sorted()
                            .toList()))
            .sorted(Comparator.comparing(ApplicationConfigurationPlan.Permission::code))
            .toList();
    List<ApplicationConfigurationPlan.Grant> grants =
        roleRows.stream()
            .map(
                row ->
                    new ApplicationConfigurationPlan.Grant(
                        row.getId(),
                        row.getPermissions().stream()
                            .filter(
                                permission -> permission.getSystem().getId().equals(system.getId()))
                            .map(PermissionEntity::getCode)
                            .sorted()
                            .toList()))
            .toList();

    ApplicationConfigurationPlan plan =
        new ApplicationConfigurationPlan(
            "",
            profile == null ? null : profile.getEntryUrl(),
            profile == null ? null : profile.getLoginPermissionCode(),
            apiValues,
            permissionValues,
            grants);
    SystemResult view = cn.edu.xmu.clonefactory.util.CloneFactory.copy(new SystemResult(), system);
    view.setEnabled(system.isEnabled());
    view.setEntryUrl(profile == null ? null : profile.getEntryUrl());
    List<String> facts =
        new ArrayList<>(
            List.of(
                system.getId().toString(),
                system.getCode(),
                system.getName(),
                Boolean.toString(system.isEnabled())));
    for (RoleEntity role : roleRows)
      facts.addAll(
          List.of(
              role.getId().toString(),
              role.getCode(),
              role.getName(),
              role.getType().name(),
              Boolean.toString(role.isEnabled())));
    return new ApplicationConfigurationSnapshot(
        view,
        plan.withFingerprint(codec.fingerprint(plan, facts)),
        roleRows.stream()
            .map(
                row ->
                    new ApplicationConfigurationSnapshot.RoleOption(
                        row.getId(),
                        row.getCode(),
                        row.getName(),
                        row.getType().name(),
                        row.isEnabled()))
            .toList());
  }

  /** 写入只做差量，其他应用的权限和所有人员角色保持原样。 */
  private void persist(
      ApplicationSystemEntity system, ApplicationConfigurationDecision.Changes desired, Catalog catalog) {

    Map<String, ApiResourceEntity> apiRows = new LinkedHashMap<>();
    for (ApiResourceEntity row : catalog.apis())
      apiRows.put(row.getHttpMethod() + " " + row.getPathTemplate(), row);
    for (ApplicationConfigurationPlan.Api value : desired.apis()) {
      ApiResourceEntity row = apiRows.get(value.key());
      if (row == null) {
        row = new ApiResourceEntity(system, value.method(), value.path());
        apiRows.put(value.key(), row);
      }
      row.setEnabled(value.enabled());
      apis.save(row);
    }
    Map<String, PermissionEntity> permissionRows = new LinkedHashMap<>();
    for (PermissionEntity row : catalog.permissions()) {
      row.moveTo(null);
      permissionRows.put(row.getCode(), row);
    }
    for (ApplicationConfigurationPlan.Permission value : desired.permissions()) {
      PermissionEntity row = permissionRows.get(value.code());
      if (row == null) {
        row =
            new PermissionEntity(
                system, value.code(), value.name(), PermissionType.valueOf(value.type()));
      }
      row.rename(value.name());
      row.changeType(PermissionType.valueOf(value.type()));
      row.setEnabled(value.enabled());
      // 新权限先取得主键，后续角色授权签名依赖持久化编号。
      if (row.getId() == null) permissionRows.put(value.code(), permissions.save(row));
    }
    for (ApplicationConfigurationPlan.Permission value : desired.permissions()) {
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
    }
    Map<Long, RoleEntity> roleRows = new HashMap<>();
    catalog.roles().forEach(role -> roleRows.put(role.getId(), role));
    for (ApplicationConfigurationPlan.Grant grant : desired.grants()) {
      RoleEntity row = roleRows.get(grant.roleId());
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
    // 在当前保存边界检查映射唯一约束，失败时目录和角色授权一起回滚。
    permissions.saveAllAndFlush(permissionRows.values());
  }
}
