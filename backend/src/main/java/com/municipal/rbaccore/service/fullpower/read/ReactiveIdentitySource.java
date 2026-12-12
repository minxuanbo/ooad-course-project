package com.municipal.rbaccore.service.fullpower.read;

import com.municipal.rbaccore.service.fullpower.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import reactor.core.publisher.Mono;

/** 满血版身份读模型仅依赖当前响应式事务内的领域事实。 */
public interface ReactiveIdentitySource {
  /** 在一个连接上的可重复读快照内执行一次只读用例。 */
  <T> Mono<T> snapshot(Mono<T> read);

  /** 恢复主体的直接角色、可达父角色和权限事实，缺少人员时返回空。 */
  Mono<AuthorizationFacts> facts(Long id);

  /** 管理身份投影需要可信根及有效组织关系。 */
  Mono<OrganizationFacts> organization();

  /** 已启用且已接入的应用登录配置，停用或未登记时返回空。 */
  Mono<ExternalApplication> application(String code);

  /** 授权版本与当前领域事实从同一个提交快照取得。 */
  Mono<String> version();

  /** 登记的外部应用可不要求特定登录短码。 */
  record ExternalApplication(String loginPermission) {}
}
