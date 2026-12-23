package com.municipal.rbaccore.service.port.security;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** 已评审的RBAC自身目录，与Excel中系统管理后台等业务系统分开。 */
public final class RbacCatalog {
  public static final String SYSTEM_CODE = "rbac";
  public static final String LOGIN_CODE = "rbac.login";
  public static final Route LOGIN_ROUTE = new Route("POST", "/api/auth/login");
  public static final Set<String> PERSONNEL =
      Set.of(
          LOGIN_CODE,
          "rbac.users.read",
          "rbac.roles.read",
          "rbac.roles.permissions.read",
          "rbac.departments.tree.read",
          "rbac.users.roles.read",
          "rbac.users.roles.candidates.read",
          "rbac.users.roles.write",
          "rbac.users.disable",
          "rbac.users.department.write",
          "rbac.departments.read",
          "rbac.departments.write",
          "rbac.departments.create",
          "rbac.departments.delete");

  private static final Map<String, List<Route>> PERMISSION_ROUTES = definitions();
  private static final Set<String> GLOBAL_MENUS =
      Set.of("rbac.systems.menu", "rbac.resources.menu", "rbac.logs.menu", "rbac.roles.constraints.menu");

  private RbacCatalog() {}

  /** 每个操作独立授权，批量导入的三个步骤共享同一个按钮。 */
  public static Map<String, List<Route>> definitions() {
    Map<String, List<Route>> definitions = new LinkedHashMap<>();
    definitions.put("rbac.departments.read", List.of(route("GET", "/api/departments")));
    definitions.put("rbac.departments.create", List.of(route("POST", "/api/departments")));
    definitions.put("rbac.departments.write", List.of(route("PATCH", "/api/departments/{id}")));
    definitions.put("rbac.departments.delete", List.of(route("DELETE", "/api/departments/{id}")));
    definitions.put("rbac.departments.tree.read", List.of(route("GET", "/api/departments/tree")));
    definitions.put("rbac.users.read", List.of(route("GET", "/api/users")));
    definitions.put("rbac.users.profile.write", List.of(route("PUT", "/api/users/{id}/profile")));
    definitions.put("rbac.users.create", List.of(route("POST", "/api/users")));
    definitions.put(
        "rbac.users.permissions.read", List.of(route("GET", "/api/users/{id}/permissions")));
    definitions.put("rbac.users.roles.read", List.of(route("GET", "/api/users/{id}/roles")));
    definitions.put(
        "rbac.users.roles.candidates.read",
        List.of(route("GET", "/api/users/{id}/assignable-roles")));
    definitions.put("rbac.users.roles.write", List.of(route("PUT", "/api/users/{id}/roles")));
    definitions.put("rbac.users.disable", List.of(route("PATCH", "/api/users/{id}/status")));
    definitions.put(
        "rbac.users.department.write", List.of(route("PUT", "/api/users/{id}/department")));
    definitions.put("rbac.systems.read", List.of(route("GET", "/api/systems")));
    definitions.put("rbac.resources.read", List.of(route("GET", "/api/permissions/tree")));
    definitions.put("rbac.apis.read", List.of(route("GET", "/api/api-resources")));
    definitions.put(
        "rbac.resources.apis.read", List.of(route("GET", "/api/permissions/{id}/apis")));
    definitions.put("rbac.resources.write", List.of(route("PATCH", "/api/permissions/{id}")));
    definitions.put("rbac.apis.write", List.of(route("PATCH", "/api/api-resources/{id}")));
    definitions.put(
        "rbac.resources.apis.write", List.of(route("PUT", "/api/permissions/{id}/apis")));
    definitions.put("rbac.roles.read", List.of(route("GET", "/api/roles")));
    definitions.put(
        "rbac.roles.permissions.read", List.of(route("GET", "/api/roles/{id}/permissions")));
    definitions.put("rbac.roles.create", List.of(route("POST", "/api/roles")));
    definitions.put("rbac.roles.write", List.of(route("PATCH", "/api/roles/{id}")));
    definitions.put(
        "rbac.roles.permissions.write", List.of(route("PUT", "/api/roles/{id}/permissions")));
    definitions.put("rbac.logs.read", List.of(route("GET", "/api/authorization-logs")));
    definitions.put("rbac.logs.detail.read", List.of(route("GET", "/api/authorization-logs/{id}")));
    definitions.put(LOGIN_CODE, List.of(LOGIN_ROUTE));
    definitions.put("rbac.systems.create", List.of(route("POST", "/api/systems")));
    definitions.put("rbac.systems.page.read", List.of(route("GET", "/api/systems/page")));
    definitions.put("rbac.systems.write", List.of(route("PATCH", "/api/systems/{id}")));
    definitions.put("rbac.systems.remove", List.of(route("DELETE", "/api/systems/{id}")));
    definitions.put(
        "rbac.systems.configuration.read", List.of(route("GET", "/api/systems/{id}/configuration")));
    definitions.put(
        "rbac.systems.configuration.import",
        List.of(route("POST", "/api/systems/{id}/configuration/import")));
    definitions.put(
        "rbac.systems.configuration.save",
        List.of(route("POST", "/api/systems/{id}/configuration/save")));
    definitions.put("rbac.roles.hierarchy.read", List.of(route("GET", "/api/roles/{id}/parents")));
    definitions.put("rbac.roles.hierarchy.write", List.of(route("PUT", "/api/roles/{id}/parents")));
    definitions.put("rbac.roles.constraints.read", List.of(route("GET", "/api/role-constraints")));
    definitions.put("rbac.roles.constraints.create", List.of(route("POST", "/api/role-constraints")));
    definitions.put("rbac.roles.constraints.write", List.of(route("PUT", "/api/role-constraints/{id}")));
    definitions.put("rbac.roles.constraints.remove", List.of(route("DELETE", "/api/role-constraints/{id}")));
    definitions.put(
        "rbac.users.import",
        List.of(
            route("GET", "/api/users/import/template"),
            route("POST", "/api/users/import/preview"),
            route("POST", "/api/users/import/confirm")));
    definitions.put(
        "rbac.systems.delete", List.of(route("DELETE", "/api/systems/{id}/registration")));
    definitions.put("rbac.roles.delete", List.of(route("DELETE", "/api/roles/{id}")));
    return java.util.Collections.unmodifiableMap(definitions);
  }

  /** 提供通俗的中文展示名称；编码用于稳定关联，不按展示名称鉴权。 */
  public static Map<String, String> displayNames() {
    return Map.ofEntries(
        Map.entry(LOGIN_CODE, "登录RBAC"),
        Map.entry("rbac.users.import", "批量导入员工"),
        Map.entry("rbac.systems.delete", "删除应用"),
        Map.entry("rbac.roles.delete", "删除角色"),
        Map.entry("rbac.systems.configuration.read", "查看应用配置"),
        Map.entry("rbac.systems.configuration.import", "预览应用接口"),
        Map.entry("rbac.systems.configuration.save", "保存应用配置"),
        Map.entry("rbac.systems.create", "新增受管应用"),
        Map.entry("rbac.systems.page.read", "查询受管应用"),
        Map.entry("rbac.systems.write", "编辑和启用应用"),
        Map.entry("rbac.systems.remove", "停用应用"),
        Map.entry("rbac.departments.read", "查看部门目录"),
        Map.entry("rbac.departments.write", "修改部门名称"),
        Map.entry("rbac.departments.create", "新增下级部门"),
        Map.entry("rbac.departments.delete", "删除空部门"),
        Map.entry("rbac.departments.tree.read", "查看部门树"),
        Map.entry("rbac.users.read", "查询人员"),
        Map.entry("rbac.users.profile.write", "编辑员工"),
        Map.entry("rbac.users.create", "新增员工"),
        Map.entry("rbac.users.permissions.read", "查看人员有效权限"),
        Map.entry("rbac.users.roles.read", "查看人员角色"),
        Map.entry("rbac.users.roles.candidates.read", "查询可授予角色"),
        Map.entry("rbac.users.roles.write", "分配人员角色"),
        Map.entry("rbac.users.disable", "停用人员"),
        Map.entry("rbac.users.department.write", "调动部门归属"),
        Map.entry("rbac.systems.read", "查看系统目录"),
        Map.entry("rbac.resources.read", "查看权限树"),
        Map.entry("rbac.apis.read", "查询API资源"),
        Map.entry("rbac.resources.apis.read", "查看API映射"),
        Map.entry("rbac.resources.write", "维护权限属性"),
        Map.entry("rbac.apis.write", "启停API资源"),
        Map.entry("rbac.resources.apis.write", "配置API映射"),
        Map.entry("rbac.roles.read", "查询角色"),
        Map.entry("rbac.roles.permissions.read", "查看角色权限"),
        Map.entry("rbac.roles.create", "新建角色"),
        Map.entry("rbac.roles.write", "修改角色"),
        Map.entry("rbac.roles.permissions.write", "配置角色权限"),
        Map.entry("rbac.roles.hierarchy.read", "查看角色继承"),
        Map.entry("rbac.roles.hierarchy.write", "配置角色继承"),
        Map.entry("rbac.roles.constraints.read", "查看授权约束"),
        Map.entry("rbac.roles.constraints.create", "新增授权约束"),
        Map.entry("rbac.roles.constraints.write", "修改授权约束"),
        Map.entry("rbac.roles.constraints.remove", "移除授权约束"),
        Map.entry("rbac.logs.read", "查询鉴权日志"),
        Map.entry("rbac.logs.detail.read", "查看鉴权日志详情"));
  }

  /** 七个页面菜单显式映射自己的读取API，不取得子按钮的写入能力。 */
  public static Map<String, String> menus() {
    Map<String, String> menus = new LinkedHashMap<>();
    menus.put("rbac.systems.menu", "应用管理");
    menus.put("rbac.workspace", "人员管理");
    menus.put("rbac.roles.menu", "角色与权限");
    menus.put("rbac.roles.constraints.menu", "授权约束");
    menus.put("rbac.resources.menu", "资源与API");
    menus.put("rbac.logs.menu", "鉴权日志");
    menus.put("rbac.departments.menu", "部门管理");
    return java.util.Collections.unmodifiableMap(menus);
  }

  /** 菜单显式映射页面的读取API，不包含该页写按钮，关联不是父子继承。 */
  public static Map<String, List<Route>> menuRoutes() {
    return Map.of(
        "rbac.workspace",
            List.of(route("GET", "/api/users"), route("GET", "/api/departments/tree")),
        "rbac.departments.menu", List.of(route("GET", "/api/departments")),
        "rbac.roles.constraints.menu", List.of(route("GET", "/api/role-constraints")),
        "rbac.roles.menu",
            List.of(route("GET", "/api/roles"), route("GET", "/api/roles/{id}/permissions")),
        "rbac.resources.menu",
            List.of(route("GET", "/api/permissions/tree"), route("GET", "/api/api-resources"),
                route("GET", "/api/permissions/{id}/apis")),
        "rbac.systems.menu",
            List.of(route("GET", "/api/systems"), route("GET", "/api/systems/page")),
        "rbac.logs.menu",
            List.of(route("GET", "/api/authorization-logs"), route("GET", "/api/authorization-logs/{id}")));
  }

  /** 原始角色回执只复算当时的目录摘要，不参与新库的菜单发布。 */
  public static Map<String, List<Route>> receiptMenuRoutes() {
    Map<String, List<Route>> routes = new LinkedHashMap<>();
    routes.put("rbac.systems.menu", List.of(route("GET", "/api/systems"), route("GET", "/api/systems/page")));
    routes.put("rbac.workspace", List.of(route("GET", "/api/users")));
    routes.put("rbac.roles.menu", List.of(route("GET", "/api/roles")));
    routes.put("rbac.roles.constraints.menu", List.of(route("GET", "/api/role-constraints")));
    routes.put("rbac.resources.menu", List.of(route("GET", "/api/permissions/tree"), route("GET", "/api/api-resources")));
    routes.put("rbac.logs.menu", List.of(route("GET", "/api/authorization-logs")));
    routes.put("rbac.departments.menu", List.of(route("GET", "/api/departments")));
    return java.util.Collections.unmodifiableMap(routes);
  }

  /** 标识首次目录中已有对应页面菜单的基础读取编码。 */
  public static boolean isMenuBaseRead(String code, String menuCode) {
    return switch (code) {
      case "rbac.roles.constraints.read",
          "rbac.roles.permissions.read",
          "rbac.resources.apis.read",
          "rbac.logs.detail.read",
          "rbac.users.read",
          "rbac.departments.tree.read",
          "rbac.departments.read",
          "rbac.roles.read",
          "rbac.systems.read",
          "rbac.systems.page.read",
          "rbac.resources.read",
          "rbac.apis.read",
          "rbac.logs.read" ->
          parentCode(code).equals(menuCode);
      default -> false;
    };
  }

  /** 旧读取项只在当前映射和组织范围均匹配时归入页面菜单。 */
  public static String navigationMenuForRead(
      String code, Predicate<Route> mapsActiveRoute, boolean global) {
    String menu = parentCode(code);
    // 旧目录中只授详情不会取得页面列表，摘要不能将它显示为完整菜单。
    if (Set.of("rbac.roles.permissions.read", "rbac.resources.apis.read", "rbac.logs.detail.read")
        .contains(code)) return null;
    if (!isMenuBaseRead(code, menu) || (!global && GLOBAL_MENUS.contains(menu))) return null;
    return PERMISSION_ROUTES.get(code).stream().allMatch(mapsActiveRoute) ? menu : null;
  }

  /** 目录父级只组织展示，不参与权限继承或组织管理范围判定。 */
  public static String parentCode(String code) {
    if (LOGIN_CODE.equals(code)) return null;
    if (code.startsWith("rbac.systems.")) return "rbac.systems.menu";
    if (code.startsWith("rbac.users.") || code.equals("rbac.departments.tree.read"))
      return "rbac.workspace";
    if (code.startsWith("rbac.departments.")) return "rbac.departments.menu";
    if (code.startsWith("rbac.roles.constraints.")) return "rbac.roles.constraints.menu";
    if (code.startsWith("rbac.roles.")) return "rbac.roles.menu";
    if (code.startsWith("rbac.logs.")) return "rbac.logs.menu";
    return "rbac.resources.menu";
  }

  /** K保留原17项恢复维护模板，不包含日志、停用、调动及新增部门操作。 */
  public static Set<Route> maintenanceRoutes() {
    return definitions().entrySet().stream()
        .filter(
            entry ->
                !Set.of(
                        LOGIN_CODE,
                        "rbac.systems.configuration.read",
                        "rbac.systems.configuration.import",
                        "rbac.systems.configuration.save",
                        "rbac.systems.create",
                        "rbac.systems.page.read",
                        "rbac.systems.write",
                        "rbac.systems.remove",
                        "rbac.logs.read",
                        "rbac.logs.detail.read",
                        "rbac.users.profile.write",
                        "rbac.users.create",
                        "rbac.users.import",
                        "rbac.systems.delete",
                        "rbac.roles.delete",
                        "rbac.users.permissions.read",
                        "rbac.roles.hierarchy.read",
                        "rbac.roles.hierarchy.write",
                        "rbac.roles.constraints.read",
                        "rbac.roles.constraints.create",
                        "rbac.roles.constraints.write",
                        "rbac.roles.constraints.remove",
                        "rbac.users.disable",
                        "rbac.users.department.write",
                        "rbac.departments.read",
                        "rbac.departments.write",
                        "rbac.departments.create",
                        "rbac.departments.delete")
                    .contains(entry.getKey()))
        .flatMap(entry -> entry.getValue().stream())
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 保持目录定义简洁，实际请求路径来自Spring匹配结果。 */
  private static Route route(String method, String path) {
    return new Route(method, path);
  }

  /** API资源的真实HTTP方法与服务端路径模板。 */
  public record Route(String method, String path) {}
}
