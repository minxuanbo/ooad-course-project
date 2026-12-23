package com.municipal.rbaccore.service.port.identity;

import com.municipal.rbaccore.service.port.security.RbacCatalog;
import java.util.List;
import java.util.Map;

/** 老师协议中的主体、领域身份和当前短权限码，不作为授权缓存。 */
public record ApplicationIdentityResult(
    String subject,
    List<String> roles,
    List<String> permissions,
    String system,
    Map<String, List<RbacCatalog.Route>> permissionApis) {

  /** 用本次应用投影中有效路由的实际方法和路径精确匹配。 */
  public boolean allowsRoute(String method, String path) {
    RbacCatalog.Route route = new RbacCatalog.Route(method, path);
    return permissionApis.values().stream().anyMatch(routes -> routes.contains(route));
  }
}
