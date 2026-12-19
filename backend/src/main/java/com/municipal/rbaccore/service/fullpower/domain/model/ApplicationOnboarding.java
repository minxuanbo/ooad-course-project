package com.municipal.rbaccore.service.fullpower.domain.model;

import com.municipal.rbaccore.service.fullpower.domain.model.Permission.Type;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import lombok.Getter;
import lombok.experimental.Accessors;

/** 应用接入配置聚合，维护树、映射及角色子集的完整一致性。 */
@Getter
@Accessors(fluent = true)
public final class ApplicationOnboarding {
  private ApplicationSystem application;
  private Configuration configuration;
  private final List<RoleOption> roles;
  /** 仓储定位使用领域键，不把HTTP参数类型直接作为仓储契约。 */
  public record Key(Long systemId) {}

  /** 当前事实以只读集合保留，调用者不能绕过聚合修改。 */
  public ApplicationOnboarding(
      ApplicationSystem application, Configuration configuration, List<RoleOption> roles) {
    this.application = application;
    this.configuration = configuration;
    this.roles = List.copyOf(roles);
  }

  /** 领域API事实使用自然键，持久化主键不暴露给导入文件。 */
  public record Api(String method, String path, Boolean enabled) {
    /** 同应用方法和路径组成稳定引用。 */
    public String key() {
      return method + " " + path;
    }
  }

  /** 父级只组织目录，所有实际API映射均显式指定。 */
  public record Permission(
      String code,
      String name,
      Type type,
      String parentCode,
      Boolean enabled,
      List<String> apiKeys) {
    /** 映射集合由配置自身持有，避免确认后修改。 */
    public Permission {
      apiKeys = List.copyOf(apiKeys);
    }
  }

  /** 复杂对象操作可通过显式元数据留给接入方判断。 */
  public record Operation(
      String operationId,
      String method,
      String path,
      Boolean requiresPermission,
      List<String> permissionRoles) {
    /** 操作门禁快照不与外部列表共享。 */
    public Operation {
      permissionRoles = List.copyOf(permissionRoles);
    }
  }

  /** 仅替换当前应用子集，不调整人员角色。 */
  public record Grant(Long roleId, List<String> permissionCodes) {
    /** 已校验选权不可通过原始集合修改。 */
    public Grant {
      permissionCodes = List.copyOf(permissionCodes);
    }
  }

  /** 范围与状态来自真实角色定义，不以展示名称授予资格。 */
  public record RoleOption(Long id, String code, String name, String type, Boolean enabled) {}

  /** 领域配置不含HTTP校验注解及持久化技术。 */
  public record Configuration(
      String entryUrl,
      String loginPermissionCode,
      List<Api> apis,
      List<Permission> permissions,
      List<Operation> operations,
      List<Grant> roleGrants) {
    /** 子配置均为不可变值，聚合持有输入集合的独立快照。 */
    public Configuration {
      apis = List.copyOf(apis);
      permissions = List.copyOf(permissions);
      operations = List.copyOf(operations);
      roleGrants = List.copyOf(roleGrants);
    }
  }

  /** 检查配置完整性，启用应用另需满足运行准入条件。 */
  public List<String> problems(Configuration desired, boolean activating) {
    Configuration current = configuration;

    List<String> errors = new ArrayList<>();
    Map<String, Api> apiIndex = new LinkedHashMap<>();
    for (Api api : desired.apis())
      if (apiIndex.putIfAbsent(api.key(), api) != null) errors.add("API方法和路径重复：" + api.key());
    Map<String, Permission> permissionIndex = new LinkedHashMap<>();
    for (Permission permission : desired.permissions())
      if (permissionIndex.putIfAbsent(permission.code(), permission) != null)
        errors.add("权限编码重复：" + permission.code());
    for (Api api : current.apis())
      if (!apiIndex.containsKey(api.key())) errors.add("已有API须保留，可显式停用：" + api.key());
    for (Permission permission : current.permissions())
      if (!permissionIndex.containsKey(permission.code()))
        errors.add("已有权限须保留，可显式停用：" + permission.code());
    Set<String> effectivelyMappedApis = new HashSet<>();
    for (Permission permission : desired.permissions()) {
      if (new HashSet<>(permission.apiKeys()).size() != permission.apiKeys().size())
        errors.add("API映射重复：" + permission.code());
      for (String key : permission.apiKeys())
        if (!apiIndex.containsKey(key)) errors.add("API映射不属于当前应用草稿：" + key);
      if (permission.enabled()) {
        boolean fullyMapped =
            !permission.apiKeys().isEmpty()
                && permission.apiKeys().stream()
                    .allMatch(key -> apiIndex.containsKey(key) && apiIndex.get(key).enabled());
        if (fullyMapped) {
          effectivelyMappedApis.addAll(permission.apiKeys());
        } else if (permission.type() == Type.API) {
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
        Permission node = permissionIndex.get(cursor);
        if (node == null) {
          errors.add("父权限不在当前应用：" + cursor);
          break;
        }
        cursor = node.parentCode();
        if (cursor != null
            && !cursor.isBlank()
            && permissionIndex.containsKey(cursor)
            && permissionIndex.get(cursor).type() != Type.MENU) {
          errors.add("父权限必须是菜单：" + cursor);
          break;
        }
      }
    }
    Permission login = permissionIndex.get(desired.loginPermissionCode());
    if (login == null || !login.enabled() || login.type() == Type.API || !login.apiKeys().isEmpty())
      errors.add("请在「菜单与权限」中选择一个已启用、未绑定业务接口的菜单或按钮作为登录资格");
    Set<String> operationIds = new HashSet<>();
    Set<String> roleCodes =
        roles.stream().map(RoleOption::code).collect(java.util.stream.Collectors.toSet());
    for (Operation operation : desired.operations()) {
      if (!operationIds.add(operation.operationId()))
        errors.add("操作编码重复。请在「API 接口」中为每项操作填写不同编码。重复编码为 " + operation.operationId());
      if (new HashSet<>(operation.permissionRoles()).size() != operation.permissionRoles().size()
          || !roleCodes.containsAll(operation.permissionRoles()))
        errors.add("操作条件角色不存在或重复：" + operation.operationId());
      if (operation.requiresPermission()) {
        String key = operation.method() + " " + operation.path();
        if (!apiIndex.containsKey(key)) errors.add("请在「API 接口」中登记受控操作对应的接口。操作编码为 " + operation.operationId());
        else if (activating && apiIndex.get(key).enabled() && !effectivelyMappedApis.contains(key))
          errors.add("请在「菜单与权限」中为受控操作关联已启用的权限和接口。操作编码为 " + operation.operationId());
      }
    }
    Set<Long> roleIds =
        roles.stream().map(RoleOption::id).collect(java.util.stream.Collectors.toSet());
    Set<Long> selected = new HashSet<>();
    for (Grant grant : desired.roleGrants()) {
      if (!selected.add(grant.roleId()) || !roleIds.contains(grant.roleId()))
        errors.add("角色不存在或重复：" + grant.roleId());
      if (new HashSet<>(grant.permissionCodes()).size() != grant.permissionCodes().size()
          || !permissionIndex.keySet().containsAll(grant.permissionCodes()))
        errors.add("角色权限不属于本应用草稿或重复：" + grant.roleId());
    }
    return errors.stream().distinct().toList();
  }

  /** 使用已保存的配置启用应用，角色关联没有变更。 */
  public ApplicationOnboarding activateSaved() {
    requireValid(configuration, true);
    connect();
    return this;
  }

  /** 提交草稿和启用已保存的配置遵循同样的完整性检查。 */
  private void requireValid(Configuration desired, boolean activate) {
    List<String> errors = problems(desired, activate);
    if (!errors.isEmpty()) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.ONBOARDING_INVALID, String.join("；", errors));
    }
  }

  /** 通过校验后同时启用应用并确认接入。 */
  private void connect() {
    application = application.revise(null, true, ApplicationSystem.Connection.CONNECTED);
  }

  /** 聚合完成草稿、角色协作权限和启用检查后，才替换自身状态。 */
  public ApplicationOnboarding configure(
      Configuration desired, boolean activate, BooleanSupplier roleGrantAuthority) {
    requireValid(desired, activate);
    if (changesGrants(desired) && !roleGrantAuthority.getAsBoolean()) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.ROLE_GRANTS_WRITE_DENIED, "修改角色选权还需要角色授权权限");
    }
    if (activate) {
      connect();
    }
    configuration = desired;
    return this;
  }

  /** 忽略顺序比较本应用真正将写入的角色权限子集。 */
  private boolean changesGrants(Configuration desired) {
    Map<Long, Set<String>> existing = configuration.roleGrants().stream().collect(
        Collectors.toUnmodifiableMap(Grant::roleId, grant -> Set.copyOf(grant.permissionCodes())));
    return desired.roleGrants().stream()
        .anyMatch(grant -> !Set.copyOf(grant.permissionCodes()).equals(existing.get(grant.roleId())));
  }
}
