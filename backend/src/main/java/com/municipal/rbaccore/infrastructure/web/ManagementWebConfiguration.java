package com.municipal.rbaccore.infrastructure.web;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 由控制器的管理标记统一选择需要提前鉴权的请求。 */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class ManagementWebConfiguration implements WebMvcConfigurer {
  private final ManagementPreflight preflight;

  /** preHandle早于请求参数解析，管理入口由处理器上的注解判定。 */
  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(preflight);
  }
}
