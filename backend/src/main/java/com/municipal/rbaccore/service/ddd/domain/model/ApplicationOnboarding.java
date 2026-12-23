package com.municipal.rbaccore.service.ddd.domain.model;

import com.municipal.rbaccore.service.ddd.domain.model.Permission.Type;
import java.util.*;

/** 应用接入配置聚合，维护树、映射及角色子集的完整一致性。 */
public record ApplicationOnboarding(
    ApplicationSystem application, Configuration configuration, List<RoleOption> roles) {
  /** 登记时只创建固定的登录权限，不向任何已有角色分配它。 */
  public static ApplicationOnboarding register(ApplicationSystem application, String entryUrl) {
    Permission login = new Permission("LOGIN", "登录应用", Type.MENU, null, true, List.of());
    Configuration initial = new Configuration(
        entryUrl, login.code(), List.of(), List.of(login), List.of());
    return new ApplicationOnboarding(application, initial, List.of());
  }

  /** 仓储定位使用领域键，不把HTTP参数类型直接作为仓储契约。 */
  public record Key(Long systemId) {}

  /** 当前事实以只读集合保留，调用者不能绕过聚合修改。 */
  public ApplicationOnboarding {
    roles = List.copyOf(roles);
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
      List<Grant> roleGrants) {
    /** 子配置均为不可变值，聚合持有输入集合的独立快照。 */
    public Configuration {
      apis = List.copyOf(apis);
      permissions = List.copyOf(permissions);
      roleGrants = List.copyOf(roleGrants);
    }
  }

  /** 校验权限树和已配置的映射，未关联权限的接口暂不授予访问。 */
  public List<String> problems(Configuration desired) {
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
        if (!fullyMapped && permission.type() == Type.API) {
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
    String code = current.loginPermissionCode();
    Permission login = permissionIndex.get(code);
    if (login == null || !login.enabled() || login.type() == Type.API
        || !Objects.equals(code, desired.loginPermissionCode())
        || login.parentCode() != null && !login.parentCode().isBlank()
        || !login.apiKeys().isEmpty()
        || !current.permissions().contains(login)
        || desired.permissions().stream().anyMatch(item -> code.equals(item.parentCode())))
      errors.add("登录资格已固定，不能修改、停用、绑定接口或设置上下级。");
    if (!Objects.equals(current.entryUrl(), desired.entryUrl()))
      errors.add("请在应用管理中修改应用地址。");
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

  /** 返回校验后的配置，应用状态与授权范围保持不变。 */
  public ApplicationOnboarding configure(Configuration desired) {
    List<String> errors = problems(desired);
    if (!errors.isEmpty()) {
      throw new DomainRuleViolation(
          DomainRuleViolation.Rule.ONBOARDING_INVALID, String.join("；", errors));
    }
    return new ApplicationOnboarding(application, desired, roles);
  }

  /** 复核现有配置后启用，不重新创建权限或分配角色。 */
  public ApplicationOnboarding activateSaved() {
    configure(configuration);
    return new ApplicationOnboarding(application.revise(null, true), configuration, roles);
  }
}
