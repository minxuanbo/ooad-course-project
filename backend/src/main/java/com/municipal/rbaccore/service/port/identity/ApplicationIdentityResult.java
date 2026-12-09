package com.municipal.rbaccore.service.port.identity;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 老师协议中的主体、领域身份和当前短权限码，不作为授权缓存。 */
public record ApplicationIdentityResult(
    String subject,
    List<String> roles,
    List<String> permissions,
    String system,
    Map<String, List<RbacCatalog.Route>> permissionApis,
    Set<String> operationRoleCodes) {
  /** 原直接角色投影没有祖先时，保留原操作角色口径。 */
  public ApplicationIdentityResult(
      String subject,
      List<String> roles,
      List<String> permissions,
      String system,
      Map<String, List<RbacCatalog.Route>> permissionApis) {
    this(subject, roles, permissions, system, permissionApis, Set.copyOf(roles));
  }

  /** 保存服务器内部角色快照，HTTP 不暴露这个判断集合。 */
  public ApplicationIdentityResult {
    operationRoleCodes = Set.copyOf(operationRoleCodes);
  }

  /** 用本次应用投影中有效路由的实际方法和路径精确匹配。 */
  public boolean allowsRoute(String method, String path) {
    RbacCatalog.Route route = new RbacCatalog.Route(method, path);
    return permissionApis.values().stream().anyMatch(routes -> routes.contains(route));
  }
}
