package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan.Api;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan.Grant;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan.Operation;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan.Permission;
import com.municipal.rbaccore.service.port.onboarding.OnboardingSnapshot.RoleOption;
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
public final class OnboardingDecision {
  private OnboardingDecision() {}

  /** 校验实际变化的角色权限，省略的角色不会被写入。 */
  public static boolean changesGrants(List<Grant> before, List<Grant> proposed) {
    Map<Long, Set<String>> current = before.stream().collect(Collectors.toUnmodifiableMap(
        Grant::roleId, grant -> Set.copyOf(grant.permissionCodes())));
    return proposed.stream()
        .anyMatch(grant -> !Set.copyOf(grant.permissionCodes()).equals(current.get(grant.roleId())));
  }

  /** 根据校验阶段返回去重且有稳定顺序的中文错误。 */
  public static List<String> problems(
      OnboardingPlan current, OnboardingPlan desired, List<RoleOption> roles, boolean activating) {
    Map<String, Api> apis = index(desired.apis(), Api::key);
    Map<String, Permission> permissions = index(desired.permissions(), Permission::code);
    Set<String> mapped = desired.permissions().stream().filter(Permission::enabled)
        .filter(permission -> fullyMapped(permission, apis))
        .flatMap(permission -> permission.apiKeys().stream()).collect(Collectors.toUnmodifiableSet());
    Set<String> roleCodes = roles.stream().map(RoleOption::code).collect(Collectors.toUnmodifiableSet());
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
        message(!validLogin(desired.loginPermissionCode(), permissions),
            "请在「菜单与权限」中选择一个已启用、未绑定业务接口的菜单或按钮作为登录资格"),
        withDuplicates(desired.operations(), Operation::operationId, (operation, duplicate) ->
            operationProblems(operation, duplicate, roleCodes, apis, mapped, activating)),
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

  /** 登录资格是启用的前端权限且不能绑定业务 API。 */
  private static boolean validLogin(String code, Map<String, Permission> permissions) {
    Permission login = code == null ? null : permissions.get(code);
    return login != null && login.enabled() && !"API".equals(login.type()) && login.apiKeys().isEmpty();
  }

  /** 只有启用阶段才强制所有受控启用接口能从一个有效权限通行。 */
  private static Stream<String> operationProblems(
      Operation operation, boolean duplicate, Set<String> roleCodes,
      Map<String, Api> apis, Set<String> mapped, boolean activating) {
    String key = operation.method() + " " + operation.path();
    Api api = apis.get(key);
    return Stream.of(
        message(duplicate,
            "操作编码重复。请在「API 接口」中为每项操作填写不同编码。重复编码为 " + operation.operationId()),
        message(repeated(operation.permissionRoles()) || !roleCodes.containsAll(operation.permissionRoles()),
            "操作条件角色不存在或重复：" + operation.operationId()),
        message(operation.requiresPermission() && api == null,
            "请在「API 接口」中登记受控操作对应的接口。操作编码为 " + operation.operationId()),
        message(operation.requiresPermission() && activating && api != null && api.enabled() && !mapped.contains(key),
            "请在「菜单与权限」中为受控操作关联已启用的权限和接口。操作编码为 " + operation.operationId()))
        .flatMap(Function.identity());
  }

  /** 统一比较保持原始长度的关系和唯一编号的个数。 */
  private static boolean repeated(List<?> values) {
    return values.stream().distinct().count() != values.size();
  }

  /** 仅失败条件产生一条校验消息。 */
  private static Stream<String> message(boolean invalid, String text) {
    return invalid ? Stream.of(text) : Stream.empty();
  }
}
