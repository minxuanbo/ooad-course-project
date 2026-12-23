package com.municipal.rbaccore.r44;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.config.ImportStrategySelector;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** 装配选择与函数式核心的依赖边界。 */
class R44FunctionalBoundaryTest {
  /** 核心类不得借助数据库、容器或事务外壳做判断。 */
  @Test
  @DisplayName("TC-R44 函数式核心只依赖 JDK、协议值和核心自身")
  void R44_core() {
    String core = "com.municipal.rbaccore.service.functional.core";
    classes().that().resideInAPackage(core + "..")
        .should().onlyDependOnClassesThat().resideInAnyPackage(
            "java..", core + "..", "com.municipal.rbaccore.service.port..")
        .check(new ClassFileImporter().importPackages(core));
  }

  /** 主工程策略参数不得让 MVC 过滤器误以为存在响应式分流。 */
  @Test
  @DisplayName("TC-R44 独立入口拒绝主工程的策略配置")
  void R44_invalidStrategy() {
    for (String strategy : new String[] {"structured", "ddd", "fullpower", "unknown"}) {
      MockEnvironment environment = new MockEnvironment().withProperty("app.backend-strategy", strategy);
      assertThrows(IllegalArgumentException.class,
          () -> new ImportStrategySelector(environment));
    }
  }
}
