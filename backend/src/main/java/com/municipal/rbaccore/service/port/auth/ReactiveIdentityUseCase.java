package com.municipal.rbaccore.service.port.auth;

import com.municipal.rbaccore.service.port.identity.ApplicationIdentityResult;
import reactor.core.publisher.Mono;

/** HTTP 响应式身份读取端口，和现行同步入口共用协议结果。 */
public interface ReactiveIdentityUseCase {
  /** 通过请求回调显式携带身份，避免跨线程读取 Servlet 上下文。 */
  interface RequestIdentity {
    /** 记录已验证且启用的账号。 */
    void actor(Long id, String username);

    /** 记录已通过应用状态检查的受众。 */
    void application(String code);
  }

  /** 查询当前 RBAC 管理端身份。 */
  Mono<IdentityResult> management(String header, RequestIdentity request);

  /** 查询当前外部应用身份。 */
  Mono<ApplicationIdentityResult> external(String header, RequestIdentity request);
}
