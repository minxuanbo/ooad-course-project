package com.municipal.rbaccore.bootstrap;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;

/** 独立函数式 HTTP 入口，始终使用 MVC。 */
public final class FunctionalApplication {
  private FunctionalApplication() {}

  /** 加载 application-core-runtime 配置，以 Servlet 模式启动管理端和外部应用接口。 */
  public static void main(String[] args) {
    SpringApplication application = new SpringApplication(RuntimeConfiguration.class);
    application.setWebApplicationType(WebApplicationType.SERVLET);
    application.setDefaultProperties(Map.of("spring.config.name", "application-core-runtime"));
    application.run(args);
  }
}
