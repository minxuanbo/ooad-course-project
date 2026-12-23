package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.repository.ApplicationConfigurationRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

/** 将领域应用配置对象保存到JPA，关联采用差集，不在此决定组织范围。 */
@Repository
@RequiredArgsConstructor
public class FullPowerJpaApplicationConfigurationRepositoryAdapter implements ApplicationConfigurationRepository {

  private final ApplicationSystemJpaRepository systems;
  private final PermissionJpaRepository permissions;
  private final ApiResourceJpaRepository apis;
  private final RoleJpaRepository roles;
  private final ApplicationProfileJpaRepository profiles;

  /** 提前检查和导入预览只读取应用自身。 */
  @Override
  public Optional<ApplicationSystem> findSystem(ApplicationSystem.Key key) {
    return systems.findById(key.systemId()).map(FullPowerJpaDomainMapper::system);
  }

  /** 装配完整当前领域事实，应用是否允许编辑由应用服务判断。 */
  @Override
  public Optional<ApplicationConfiguration> find(ApplicationSystem.Key key) {
    return systems.findById(key.systemId()).map(this::load);
  }

  /** 仓储只返回领域类型，技术元数据JSON在适配层处理。 */
  private ApplicationConfiguration load(ApplicationSystemEntity system) {

    List<ApiResourceEntity> apiRows = apis.findBySystemIdOrderByIdAsc(system.getId());
    List<PermissionEntity> permissionRows = permissions.findBySystemIdOrderByIdAsc(system.getId());
    List<RoleEntity> roleRows = roles.findAll(Sort.by("id"));
    ApplicationProfileEntity profile = profiles.findById(system.getId()).orElse(null);
    List<ApplicationConfiguration.Api> apiValues =
        apiRows.stream()
            .map(
                row ->
                    new ApplicationConfiguration.Api(
                        row.getHttpMethod(), row.getPathTemplate(), row.isEnabled()))
            .sorted(Comparator.comparing(ApplicationConfiguration.Api::key))
            .toList();
    List<ApplicationConfiguration.Permission> permissionValues =
        permissionRows.stream()
            .map(
                row ->
                    new ApplicationConfiguration.Permission(
                        row.getCode(),
                        row.getName(),
                        Permission.Type.valueOf(row.getType().name()),
                        row.getParent() == null ? null : row.getParent().getCode(),
                        row.isEnabled(),
                        row.getApis().stream()
                            .map(api -> api.getHttpMethod() + " " + api.getPathTemplate())
                            .sorted()
                            .toList()))
            .sorted(Comparator.comparing(ApplicationConfiguration.Permission::code))
            .toList();
    List<ApplicationConfiguration.Grant> grants =
        roleRows.stream()
            .map(
                row ->
                    new ApplicationConfiguration.Grant(
                        row.getId(),
                        row.getPermissions().stream()
                            .filter(
                                permission -> permission.getSystem().getId().equals(system.getId()))
                            .map(PermissionEntity::getCode)
                            .sorted()
                            .toList()))
            .toList();

    ApplicationSystem application =
        new ApplicationSystem(
            system.getId(),
            system.getCode(),
            system.getName(),
            system.isEnabled());
    ApplicationConfiguration.Configuration configuration =
        new ApplicationConfiguration.Configuration(
            profile == null ? null : profile.getEntryUrl(),
            profile == null ? null : profile.getLoginPermissionCode(),
            apiValues,
            permissionValues,
            grants);
    return new ApplicationConfiguration(
        application,
        configuration,
        roleRows.stream()
            .map(
                row ->
                    new ApplicationConfiguration.RoleOption(
                        row.getId(),
                        row.getCode(),
                        row.getName(),
                        row.getType().name(),
                        row.isEnabled()))
            .toList());
  }

  /** 数据库并发或约束错误在保存边界翻译，事务整体回滚。 */
  @Override
  public void save(ApplicationConfiguration value) {
    try {
      persist(value);
    } catch (DataAccessException exception) {
      throw new BusinessException(409, "DATA_CONFLICT", "应用配置保存冲突，请刷新重试");
    }
  }

  /** 不删除权限、API或人员角色；本应用角色子集按实际差量维护。 */
  private void persist(ApplicationConfiguration aggregate) {
    ApplicationSystemEntity system = systems.findById(aggregate.application().id()).orElseThrow();
    ApplicationConfiguration.Configuration desired = aggregate.configuration();

    Map<String, ApiResourceEntity> apiRows = new LinkedHashMap<>();
    for (ApiResourceEntity row : apis.findBySystemIdOrderByIdAsc(system.getId()))
      apiRows.put(row.getHttpMethod() + " " + row.getPathTemplate(), row);
    for (ApplicationConfiguration.Api value : desired.apis()) {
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
    for (ApplicationConfiguration.Permission value : desired.permissions()) {
      PermissionEntity row = permissionRows.get(value.code());
      if (row == null) {
        row =
            new PermissionEntity(
                system, value.code(), value.name(), PermissionType.valueOf(value.type().name()));
      }
      row.rename(value.name());
      row.changeType(PermissionType.valueOf(value.type().name()));
      row.setEnabled(value.enabled());
      // 新权限先取得主键，后续角色授权签名依赖持久化编号。
      if (row.getId() == null) permissionRows.put(value.code(), permissions.save(row));
    }
    for (ApplicationConfiguration.Permission value : desired.permissions()) {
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
    for (ApplicationConfiguration.Grant grant : desired.roleGrants()) {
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
    if (!profiles.existsById(system.getId())) {
      profiles.save(new ApplicationProfileEntity(system, desired.entryUrl(), desired.loginPermissionCode()));
    }
    // 在当前保存边界检查映射唯一约束，失败时目录和角色授权一起回滚。
    permissions.saveAllAndFlush(permissionRows.values());
  }

  /** 只写入口列，避免覆盖并发配置或重新分配角色。 */
  @Override
  public void changeEntry(ApplicationSystem.Key key, ApplicationConfiguration.Entry entry) {
    ApplicationProfileEntity profile = profiles.findById(key.systemId()).orElseThrow(
        () -> BusinessException.bad("APPLICATION_CONFIGURATION_INVALID", "应用缺少登录资格，无法设置入口。"));
    profile.changeEntry(entry.url());
  }
}
