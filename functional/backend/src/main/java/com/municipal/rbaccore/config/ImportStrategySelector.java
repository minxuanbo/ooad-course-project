package com.municipal.rbaccore.config;

import com.municipal.rbaccore.service.functional.importing.FunctionalImportService;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Import;

/** 离线进程只加载函数式导入用例。 */
@Configuration(proxyBeanMethods = false)
@Import(FunctionalImportService.class)
public class ImportStrategySelector {
  /** 所有进程均在装配时核对策略，避免误用主工程的运行参数。 */
  public ImportStrategySelector(Environment environment) {
    if (!"functional".equals(environment.getProperty("app.backend-strategy", "functional"))) {
      throw new IllegalArgumentException("独立工程仅支持 functional，请移除主工程的策略参数");
    }
  }
}
