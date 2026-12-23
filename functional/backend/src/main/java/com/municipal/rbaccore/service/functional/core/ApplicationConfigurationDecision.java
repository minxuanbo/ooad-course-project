package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Api;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Grant;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Permission;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationSnapshot.RoleOption;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** 用接入草稿和当前登记事实计算校验结果，不修改应用或执行协议探测。 */
public final class ApplicationConfigurationDecision {
  private ApplicationConfigurationDecision() {}

  /** 指纹过期、草稿不合法和可执行变更互斥，拒绝时没有写入数据。 */
  public sealed interface Decision permits Stale, Invalid, Changes {}

  /** 指纹已变化，不再检查草稿或读取授权。 */
  public record Stale() implements Decision {}

  /** 保留原契约的错误顺序。 */
  public record Invalid(List<String> errors) implements Decision {
    /** 错误顺序与内容不再受调用方修改影响。 */
    public Invalid {
      errors = List.copyOf(errors);
    }
  }

  /** 接口和权限按本应用完整替换，角色授权只包含实际变化的本应用子集。 */
  public record Changes(List<Api> apis, List<Permission> permissions, List<Grant> grants)
      implements Decision {
    /** 共享协议值中的内层列表也可能来自可变的请求对象。 */
    public Changes {
      apis = List.copyOf(apis);
      permissions = permissions.stream().map(item -> new Permission(item.code(), item.name(),
          item.type(), item.parentCode(), item.enabled(), List.copyOf(item.apiKeys()))).toList();
      grants = grants.stream().map(grant ->
          new Grant(grant.roleId(), List.copyOf(grant.permissionCodes()))).toList();
    }
  }

  /** 先检查版本，再校验目录，最后比较角色子集。省略的角色不产生撤权指令。 */
  public static Decision decide(ApplicationConfigurationPlan current, ApplicationConfigurationPlan desired, List<RoleOption> roles) {
    if (!current.baseFingerprint().equals(desired.baseFingerprint())) {
      return new Stale();
    }
    List<String> errors = problems(current, desired, roles);
    if (!errors.isEmpty()) {
      return new Invalid(errors);
    }
    Map<Long, Set<String>> existing = current.roleGrants().stream().collect(Collectors.toUnmodifiableMap(
        Grant::roleId, grant -> Set.copyOf(grant.permissionCodes())));
    List<Grant> changed = desired.roleGrants().stream()
        .filter(grant -> !Set.copyOf(grant.permissionCodes()).equals(existing.get(grant.roleId())))
        .toList();
    return new Changes(desired.apis(), desired.permissions(), changed);
  }

  /** 根据校验阶段返回去重且有稳定顺序的中文错误。 */
  public static List<String> problems(
      ApplicationConfigurationPlan current, ApplicationConfigurationPlan desired, List<RoleOption> roles) {
    Map<String, Api> apis = index(desired.apis(), Api::key);
    Map<String, Permission> permissions = index(desired.permissions(), Permission::code);
    Set<Long> roleIds = roles.stream().map(RoleOption::id).collect(Collectors.toUnmodifiableSet());

    return Stream.of(
        duplicates(desired.apis(), Api::key, "API方法和路径重复："),
        duplicates(desired.permissions(), Permission::code, "权限编码重复："),
        current.apis().stream().filter(api -> !apis.containsKey(api.key()))
            .map(api -> "已有API须保留，可显式停用：" + api.key()),
        current.permissions().stream().filter(permission -> !permissions.containsKey(permission.code()))
            .map(permission -> "已有权限须保留，可显式停用：" + permission.code()),
        desired.permissions().stream()
            .flatMap(permission -> permissionProblems(permission, apis, permissions)),
        message(!validLogin(current, desired, permissions), "登录资格已固定，不能修改、停用、绑定接口或设置上下级。"),
        message(!java.util.Objects.equals(current.entryUrl(), desired.entryUrl()), "请在应用管理中修改应用地址。"),
        withDuplicates(desired.roleGrants(), Grant::roleId, (grant, duplicate) -> Stream.concat(
            message(duplicate || !roleIds.contains(grant.roleId()),
                "角色不存在或重复：" + grant.roleId()),
            message(repeated(grant.permissionCodes())
                    || !permissions.keySet().containsAll(grant.permissionCodes()),
                "角色权限不属于本应用草稿或重复：" + grant.roleId()))))
        .flatMap(Function.identity()).distinct().toList();
  }

  /** 保留稳定键的第一项供后续校验，重复项由单独规则报告。 */
  private static <K, V> Map<K, V> index(List<V> values, Function<V, K> key) {
    return values.stream().collect(Collectors.toUnmodifiableMap(key, Function.identity(), (first, ignored) -> first));
  }

  /** 发现重复时按稿件中第二次出现的顺序生成错误。 */
  private static <V> Stream<String> duplicates(List<V> values, Function<V, String> key, String label) {
    return withDuplicates(values, key, (value, duplicate) -> message(duplicate, label + key.apply(value)));
  }

  /** 以不可变首现位置表标记重复项，后续流不改变共享状态。 */
  private static <K, V> Stream<String> withDuplicates(
      List<V> values, Function<V, K> key, BiFunction<V, Boolean, Stream<String>> evaluate) {
    Map<K, Integer> first = IntStream.range(0, values.size()).boxed().collect(
        Collectors.toUnmodifiableMap(index -> key.apply(values.get(index)), index -> index, Math::min));
    return IntStream.range(0, values.size()).boxed().flatMap(index -> {
      V value = values.get(index);
      return evaluate.apply(value, first.get(key.apply(value)) < index);
    });
  }

  /** 开启有效权限需要其全部映射指向当前应用中启用的 API。 */
  private static boolean fullyMapped(Permission permission, Map<String, Api> apis) {
    return !permission.apiKeys().isEmpty() && permission.apiKeys().stream()
        .allMatch(key -> apis.containsKey(key) && apis.get(key).enabled());
  }

  /** 保持映射和父级错误按权限条目顺序展开。 */
  private static Stream<String> permissionProblems(
      Permission permission, Map<String, Api> apis, Map<String, Permission> permissions) {
    return Stream.of(
        message(repeated(permission.apiKeys()), "API映射重复：" + permission.code()),
        permission.apiKeys().stream().filter(key -> !apis.containsKey(key))
            .map(key -> "API映射不属于当前应用草稿：" + key),
        message(permission.enabled() && "API".equals(permission.type()) && !fullyMapped(permission, apis),
            "启用API权限须完整映射启用接口：" + permission.code()),
        Stream.ofNullable(parentProblem(permission.code(), permissions)))
        .flatMap(Function.identity());
  }

  /** 沿父边找第一个错误，局部访问表仅存在于当前函数调用。 */
  private static String parentProblem(String start, Map<String, Permission> permissions) {
    Set<String> visited = new HashSet<>();
    String code = start;
    while (code != null && !code.isBlank()) {
      if (!visited.add(code)) return "权限树形成循环：" + start;
      Permission node = permissions.get(code);
      if (node == null) return "父权限不在当前应用：" + code;
      code = node.parentCode();
      if (code != null && !code.isBlank() && permissions.containsKey(code)
          && !"MENU".equals(permissions.get(code).type())) {
        return "父权限必须是菜单：" + code;
      }
    }
    return null;
  }

  /** 对照本次保存前的登录定义，禁止改码、挂接父子节点或关联接口。 */
  private static boolean validLogin(
      ApplicationConfigurationPlan current, ApplicationConfigurationPlan desired, Map<String, Permission> permissions) {
    String code = current.loginPermissionCode();
    Permission login = code == null ? null : permissions.get(code);
    return login != null && code.equals(desired.loginPermissionCode())
        && current.permissions().contains(login) && login.enabled()
        && !"API".equals(login.type()) && login.apiKeys().isEmpty()
        && (login.parentCode() == null || login.parentCode().isBlank())
        && desired.permissions().stream().noneMatch(item -> code.equals(item.parentCode()));
  }

  /** 统一比较保持原始长度的关系和唯一编号的个数。 */
  private static boolean repeated(List<?> values) {
    return values.stream().distinct().count() != values.size();
  }

  /** 仅失败条件产生一条校验消息。 */
  private static Stream<String> message(boolean invalid, String text) {
    return invalid ? Stream.of(text) : Stream.empty();
  }

  /** 新应用只获得一个独立的登录定义，权限分配由管理员显式完成。 */
  public static Permission initialLogin() {
    return new Permission("LOGIN", "登录应用", "MENU", null, true, List.of());
  }

  /** 对可选入口执行确定性的空值归一。 */
  public static String address(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
