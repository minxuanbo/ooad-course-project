package com.municipal.rbaccore.service.structured.configuration;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.configuration.*;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.resource.SystemResult;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.*;

/** 结构化应用配置服务直接读写 JPA 实体，校验权限树、接口映射及角色授权。 */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class StructuredApplicationConfigurationService implements ApplicationConfigurationUseCase {

  private final ApplicationSystemJpaRepository systems;
  private final PermissionJpaRepository permissions;
  private final ApiResourceJpaRepository apis;
  private final RoleJpaRepository roles;
  private final ApplicationProfileJpaRepository profiles;

  private final StructuredGlobalManagementAccess access;
  private final StructuredPersonnelAuthority authority;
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
            ApplicationConfigurationSnapshot before = current(system);
            match(before.plan(), desired);
            List<String> errors = problems(before, desired);
            if (!errors.isEmpty())
              throw BusinessException.bad("APPLICATION_CONFIGURATION_INVALID", String.join("；", errors));
            if (grantsChanged(before.plan(), desired)
                && !authorization.allows(actor.id(), "PUT", "/api/roles/{id}/permissions"))
              throw BusinessException.forbidden();
            persist(system, desired);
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

  /** 内容指纹不缓存权限，只阻止旧草稿覆盖别人刚保存的配置。 */
  private void match(ApplicationConfigurationPlan current, ApplicationConfigurationPlan desired) {
    if (!current.baseFingerprint().equals(desired.baseFingerprint()))
      throw new BusinessException(409, "APPLICATION_CONFIGURATION_STALE", "配置已变化，请重新读取应用配置");
  }

  /** 只有实际变化的角色权限子集需要额外的角色授权API。 */
  private boolean grantsChanged(ApplicationConfigurationPlan current, ApplicationConfigurationPlan desired) {
    Map<Long, Set<String>> grants = new HashMap<>();
    for (ApplicationConfigurationPlan.Grant grant : current.roleGrants())
      grants.put(grant.roleId(), Set.copyOf(grant.permissionCodes()));
    return desired.roleGrants().stream()
        .anyMatch(grant -> !Set.copyOf(grant.permissionCodes()).equals(grants.get(grant.roleId())));
  }

  /** 启用应用前在根锁内复核已保存的配置。 */
  @Transactional(propagation = Propagation.MANDATORY)
  public void requireReady(ApplicationSystemEntity system) {
    ApplicationConfigurationSnapshot saved = current(system);
    List<String> errors = problems(saved, saved.plan());
    if (!errors.isEmpty())
      throw BusinessException.bad("APPLICATION_CONFIGURATION_INVALID", String.join("；", errors));
  }

  /** 校验权限树和已配置的映射，未关联权限的接口暂不授予访问。 */
  private List<String> problems(ApplicationConfigurationSnapshot current, ApplicationConfigurationPlan desired) {
    List<ApplicationConfigurationSnapshot.RoleOption> roles = current.roles();
    List<String> errors = new ArrayList<>();
    Map<String, ApplicationConfigurationPlan.Api> apiIndex = new LinkedHashMap<>();
    for (ApplicationConfigurationPlan.Api api : desired.apis())
      if (apiIndex.putIfAbsent(api.key(), api) != null) errors.add("API方法和路径重复：" + api.key());
    Map<String, ApplicationConfigurationPlan.Permission> permissionIndex = new LinkedHashMap<>();
    for (ApplicationConfigurationPlan.Permission permission : desired.permissions())
      if (permissionIndex.putIfAbsent(permission.code(), permission) != null)
        errors.add("权限编码重复：" + permission.code());
    for (ApplicationConfigurationPlan.Api api : current.plan().apis())
      if (!apiIndex.containsKey(api.key())) errors.add("已有API须保留，可显式停用：" + api.key());
    for (ApplicationConfigurationPlan.Permission permission : current.plan().permissions())
      if (!permissionIndex.containsKey(permission.code()))
        errors.add("已有权限须保留，可显式停用：" + permission.code());
    for (ApplicationConfigurationPlan.Permission permission : desired.permissions()) {
      if (new HashSet<>(permission.apiKeys()).size() != permission.apiKeys().size())
        errors.add("API映射重复：" + permission.code());
      for (String key : permission.apiKeys())
        if (!apiIndex.containsKey(key)) errors.add("API映射不属于当前应用草稿：" + key);
      if (permission.enabled()) {
        boolean fullyMapped = !permission.apiKeys().isEmpty()
            && permission.apiKeys().stream()
                .allMatch(key -> apiIndex.containsKey(key) && apiIndex.get(key).enabled());
        if (!fullyMapped && permission.type().equals("API")) {
          errors.add("启用API权限须完整映射启用接口：" + permission.code());
        }
      }
      Set<String> visited = new HashSet<>();
      String cursor = permission.code();
      while (cursor != null && !cursor.isBlank()) {
        if (!visited.add(cursor)) {
          errors.add("权限树形成循环：" + permission.code());
          break;
        }
        ApplicationConfigurationPlan.Permission node = permissionIndex.get(cursor);
        if (node == null) {
          errors.add("父权限不在当前应用：" + cursor);
          break;
        }
        cursor = node.parentCode();
        if (cursor != null
            && !cursor.isBlank()
            && permissionIndex.containsKey(cursor)
            && !permissionIndex.get(cursor).type().equals("MENU")) {
          errors.add("父权限必须是菜单：" + cursor);
          break;
        }
      }
    }
    String code = current.plan().loginPermissionCode();
    ApplicationConfigurationPlan.Permission login = permissionIndex.get(code);
    if (login == null || !login.enabled() || "API".equals(login.type())
        || !Objects.equals(code, desired.loginPermissionCode())
        || login.parentCode() != null && !login.parentCode().isBlank()
        || !login.apiKeys().isEmpty()
        || !current.plan().permissions().contains(login)
        || desired.permissions().stream().anyMatch(item -> code.equals(item.parentCode())))
      errors.add("登录资格已固定，不能修改、停用、绑定接口或设置上下级。");
    if (!Objects.equals(current.plan().entryUrl(), desired.entryUrl()))
      errors.add("请在应用管理中修改应用地址。");
    Set<Long> roleIds =
        roles.stream()
            .map(ApplicationConfigurationSnapshot.RoleOption::id)
            .collect(java.util.stream.Collectors.toSet());
    Set<Long> selected = new HashSet<>();
    for (ApplicationConfigurationPlan.Grant grant : desired.roleGrants()) {
      if (!selected.add(grant.roleId()) || !roleIds.contains(grant.roleId()))
        errors.add("角色不存在或重复：" + grant.roleId());
      if (new HashSet<>(grant.permissionCodes()).size() != grant.permissionCodes().size()
          || !permissionIndex.keySet().containsAll(grant.permissionCodes()))
        errors.add("角色权限不属于本应用草稿或重复：" + grant.roleId());
    }
    return errors.stream().distinct().toList();
  }

  /** 一次读取本应用完整配置，角色集合只表达权限定义，不附带人员。 */
  private ApplicationConfigurationSnapshot current(ApplicationSystemEntity system) {

    List<ApiResourceEntity> apiRows = apis.findBySystemIdOrderByIdAsc(system.getId());
    List<PermissionEntity> permissionRows = permissions.findBySystemIdOrderByIdAsc(system.getId());
    List<RoleEntity> roleRows = roles.findAll(Sort.by("id"));
    ApplicationProfileEntity profile = profiles.findById(system.getId()).orElse(null);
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
  private void persist(ApplicationSystemEntity system, ApplicationConfigurationPlan desired) {

    Map<String, ApiResourceEntity> apiRows = new LinkedHashMap<>();
    for (ApiResourceEntity row : apis.findBySystemIdOrderByIdAsc(system.getId()))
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
    for (PermissionEntity row : permissions.findBySystemIdOrderByIdAsc(system.getId())) {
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
    for (ApplicationConfigurationPlan.Grant grant : desired.roleGrants()) {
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
    // 在当前保存边界检查映射唯一约束，失败时目录和角色授权一起回滚。
    permissions.saveAllAndFlush(permissionRows.values());
  }
}
