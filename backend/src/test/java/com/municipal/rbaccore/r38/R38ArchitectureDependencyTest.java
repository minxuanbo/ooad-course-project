package com.municipal.rbaccore.r38;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.*;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** R38 核对共享接口和各实现的依赖方向，防止不同策略互相引用。 */
class R38ArchitectureDependencyTest {
  private static final String BASE = "com.municipal.rbaccore";
  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_JARS)
          .importPackages(BASE);
  private static final Path PROJECT =
      Files.isDirectory(Path.of("backend"))
          ? Path.of("")
          : Files.isDirectory(Path.of("../backend/src")) ? Path.of("..") : Path.of("");
  private static final Path SOURCE =
      PROJECT.resolve("backend/src/main/java/com/municipal/rbaccore");

  /** 主工程包含三套业务实现，独立函数式实现不进入主工程源码目录。 */
  @Test
  @DisplayName("TC-R38 主工程包含结构化、DDD 和满血模型，函数式实现独立")
  void R38_MainBackendContainsThreeStrategies() {
    assertTrue(Files.isDirectory(SOURCE.resolve("service/structured")), "缺少独立backend及结构化业务层");
    assertTrue(Files.isDirectory(SOURCE.resolve("service/ddd/domain/repository")));
    assertTrue(Files.isDirectory(SOURCE.resolve("service/ddd/application")));
    assertTrue(Files.isDirectory(SOURCE.resolve("service/fullpower/domain/repository")));
    assertTrue(Files.isDirectory(SOURCE.resolve("service/fullpower/application")));
    assertFalse(Files.exists(SOURCE.resolve("service/functional")));
    assertFalse(Files.exists(PROJECT.resolve("src/main/java")), "不得留下第二份后端源码");
  }

  /** 领域和仓储只能依赖领域对象及JDK，应用层不引用持久化和另一策略。 */
  @Test
  @DisplayName("TC-R38 DDD领域、仓储签名及应用依赖保持隔离")
  void R38_DddUsesDomainBoundary() {
    noClasses().that().resideInAPackage(BASE + ".service.ddd.domain..")
        .should().dependOnClassesThat().resideOutsideOfPackages(
            BASE + ".service.ddd.domain..", "java..")
        .check(CLASSES);
    noClasses().that().resideInAPackage(BASE + ".service.ddd.application..")
        .should().dependOnClassesThat().resideInAnyPackage(
            BASE + ".api..", BASE + ".infrastructure..", BASE + ".service.structured..",
            "jakarta.persistence..", "jakarta.servlet..", "org.springframework.data..",
            "org.springframework.web..", "org.springframework.jdbc..")
        .check(CLASSES);
    noClasses().that().resideInAPackage(BASE + ".service.structured..")
        .should().dependOnClassesThat().resideInAPackage(BASE + ".service.ddd..")
        .check(CLASSES);
  }

  /** Controller依赖可替换用例接口，不能引用实体、仓储或结构化实现。 */
  @Test
  @DisplayName("TC-R38 共享Controller只依赖公共用例接口和HTTP模型")
  void R38_ControllersDependOnUseCases() throws Exception {
    noClasses()
        .that()
        .resideInAPackage(BASE + ".api..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            BASE + ".infrastructure..", BASE + ".service.structured..",
            BASE + ".service.ddd..")
        .check(CLASSES);
    int count = 0;
    for (JavaClass controller : CLASSES) {
      if (!controller.getPackageName().startsWith(BASE + ".api.")
          || !controller.getSimpleName().endsWith("Controller")) continue;
      assertControllerContract(controller.reflect());
      count++;
    }
    assertTrue(count > 0, "必须实际导入并检查生产Controller字节码");
  }

  /** 注释声称UseCase不能使错误的注入类型通过边界验证。 */
  @Test
  @DisplayName("TC-R38 注释不能掩盖控制器错误的依赖类型")
  void R38_CommentCannotReplaceInjectedContract() {
    assertThrows(AssertionError.class, () -> assertControllerContract(MisleadingController.class));
  }

  /** UseCase只是误导性注释，该反例没有真正的公共用例接口依赖。 */
  private static class MisleadingController {
    private Object service;
  }

  /** 控制器约束集中于同一入口，反例与正式控制器执行相同验证。 */
  private void assertControllerContract(Class<?> controller) {
    int dependencies = 0;
    for (Field field : controller.getDeclaredFields()) {
      if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) continue;
      Class<?> type = field.getType();
      assertTrue(
          type.isInterface()
              && type.getPackageName().startsWith(BASE + ".service.port.")
              && type.getSimpleName().endsWith("UseCase"),
          controller.getName() + "." + field.getName() + " 必须注入公共用例接口");
      dependencies++;
    }
    assertTrue(dependencies > 0, controller + " 必须真实注入公共用例接口");
  }

  /** 用例契约不含JPA或Web类型，复制注解不能把Entity依赖带回端口。 */
  @Test
  @DisplayName("TC-R38 用例契约只表达命令结果和支撑抽象")
  void R38_PortsContainNoPersistenceOrWebTypes() throws Exception {
    noClasses()
        .that()
        .resideInAPackage(BASE + ".service.port..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            BASE + ".infrastructure..",
            BASE + ".service.structured..",
            BASE + ".service.ddd..",
            BASE + ".api..",
            "jakarta.persistence..",
            "jakarta.servlet..",
            "org.springframework..")
        .check(CLASSES);
  }

  /** 共享适配器不能调用业务编排，后续DDD持久化适配器仍可实现领域仓储并映射领域模型。 */
  @Test
  @DisplayName("TC-R38 共享基础设施不依赖三种业务应用服务")
  void R38_SharedInfrastructureDoesNotDependOnBusinessImplementation() throws Exception {
    noClasses()
        .that()
        .resideInAPackage(BASE + ".infrastructure..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(BASE + ".service.structured..", BASE + ".service.ddd.application..",
            BASE + ".service.fullpower.application..")
        .check(CLASSES);
  }

  /** 满血聚合跨对象经领域协作接口，应用与基础设施单向依赖自身领域。 */
  @Test
  @DisplayName("TC-R38 满血领域、应用、仓储和其他两套策略隔离")
  void R38_FullPowerHasAnIndependentDomainAndApplication() {
    noClasses().that().resideInAPackage(BASE + ".service.fullpower.domain..")
        .should().dependOnClassesThat(not(resideInAnyPackage(
                BASE + ".service.fullpower.domain..", "java.."))
            .and(com.tngtech.archunit.base.DescribedPredicate.describe(
                "除 Lombok 生成访问器的字节码标记", target -> !target.getName().equals("lombok.Generated"))))
        .check(CLASSES);
    noClasses().that().resideInAPackage(BASE + ".service.fullpower.application..")
        .should().dependOnClassesThat().resideInAnyPackage(
            BASE + ".infrastructure..", BASE + ".api..", "jakarta.persistence..",
            "org.springframework.data..", "org.springframework.jdbc..", "org.springframework.web..")
        .check(CLASSES);
    noClasses().that().resideInAnyPackage(
            BASE + ".service.fullpower..", BASE + ".infrastructure.persistence.fullpower..")
        .should().dependOnClassesThat().resideInAnyPackage(
            BASE + ".service.ddd..", BASE + ".service.structured..",
            BASE + ".infrastructure.persistence.ddd..")
        .check(CLASSES);
    noClasses().that().resideInAnyPackage(BASE + ".service.ddd..",
            BASE + ".service.structured..", BASE + ".api..", BASE + ".service.port..")
        .should().dependOnClassesThat().resideInAPackage(BASE + ".service.fullpower..")
        .check(CLASSES);
  }

  /** 部门类型是HTTP与用例的共同取值，不承载必须由三种实现分别执行的层级策略。 */
  @Test
  @DisplayName("TC-R38 共享部门类型只声明取值，不携带层级策略")
  void R38_DepartmentTypeContainsOnlyContractValues() {
    for (java.lang.reflect.Method method :
        com.municipal.rbaccore.service.port.department.DepartmentType.class.getDeclaredMethods()) {
      if (method.isSynthetic()) continue;
      assertTrue(
          List.of("values", "valueOf").contains(method.getName()),
          "层级判断应归具体业务实现，不能放在公共枚举：" + method.getName());
    }
  }

  /** 结构化事务脚本可以直接使用JPA仓储，HTTP及Spring Security细节必须经支撑端口隔离。 */
  @Test
  @DisplayName("TC-R38 结构化服务不依赖HTTP模型及Web安全适配器")
  void R38_StructuredServicesUseSupportPorts() throws Exception {
    noClasses()
        .that()
        .resideInAPackage(BASE + ".service.structured..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            BASE + ".api..",
            "jakarta.servlet..",
            "org.springframework.web..",
            "org.springframework.security..",
            BASE + ".infrastructure.web..",
            BASE + ".infrastructure.security..")
        .check(CLASSES);
  }
}
