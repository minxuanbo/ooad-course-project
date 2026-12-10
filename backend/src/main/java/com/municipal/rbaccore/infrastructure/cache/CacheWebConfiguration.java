package com.municipal.rbaccore.infrastructure.cache;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 将写后失效挂到全部 MVC 入口，不依赖各业务 Service 主动登记。 */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class CacheWebConfiguration implements WebMvcConfigurer {
  private final CacheInvalidationInterceptor invalidation;

  /** 拦截器只做提交后版本推进，不改变请求准入和响应。 */
  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(invalidation);
  }
}
