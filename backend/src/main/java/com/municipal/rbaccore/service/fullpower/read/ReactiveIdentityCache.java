package com.municipal.rbaccore.service.fullpower.read;

import java.util.function.Supplier;
import reactor.core.publisher.Mono;

/** 响应式身份投影缓存只接收通过逐请求准入后的结果。 */
public interface ReactiveIdentityCache {
  /** 启用后才读取当前事务中的缓存版本。 */
  boolean enabled();

  /** 按现有版本、人员及可选应用作用域读取或计算投影。 */
  <T> Mono<T> read(String name, String key, Class<T> type, Supplier<Mono<T>> origin);
}
