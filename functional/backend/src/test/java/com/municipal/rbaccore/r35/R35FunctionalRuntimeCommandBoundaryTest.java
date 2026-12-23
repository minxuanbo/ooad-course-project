package com.municipal.rbaccore.r35;

import static org.mockito.Mockito.verify;

import com.municipal.rbaccore.bootstrap.FunctionalApplication;
import com.municipal.rbaccore.shared.BootstrapLauncherFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.support.GenericApplicationContext;

/** 核对独立函数式工程的 HTTP 服务启动配置。 */
class R35FunctionalRuntimeCommandBoundaryTest {
  /** 产品入口保持Servlet类型和独立配置，不意外变成离线导入。 */
  @Test
  @DisplayName("TC-R35 产品main以Servlet和运行配置启动")
  void R35_ProductMainUsesRuntimeConfiguration() {
    GenericApplicationContext context = new GenericApplicationContext();
    context.refresh();
    try (context; MockedConstruction<SpringApplication> applications = BootstrapLauncherFixture.launcher(context)) {
      FunctionalApplication.main(new String[] {"--server.port=0"});
      SpringApplication application = applications.constructed().getFirst();
      verify(application).setWebApplicationType(WebApplicationType.SERVLET);
      verify(application).setDefaultProperties(Map.of("spring.config.name", "application-core-runtime"));
      verify(application).run(new String[] {"--server.port=0"});
    }
  }
}
