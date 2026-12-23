package com.municipal.rbaccore.r38;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.municipal.rbaccore.config.ImportStrategySelector;
import com.municipal.rbaccore.service.functional.core.RoleAccess;
import com.municipal.rbaccore.service.functional.core.RoleAssignments;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** 装配选择与函数式核心的依赖边界。 */
class R38FunctionalBoundaryTest {
  /** 核心类不得借助数据库、容器或事务外壳做判断。 */
  @Test
  @DisplayName("TC-R38 函数式核心只依赖 JDK、协议值和核心自身")
  void R38_core() {
    String core = "com.municipal.rbaccore.service.functional.core";
    JavaClasses imported = new ClassFileImporter().importPackages(core);
    classes().that().resideInAPackage(core + "..")
        .should().onlyDependOnClassesThat().resideInAnyPackage(
            "java.lang..", "java.util..", core + "..", "com.municipal.rbaccore.service.port..")
        .check(imported);
    noClasses().should().dependOnClassesThat().resideInAnyPackage(
        "java.util.concurrent..", "java.util.random..", "java.util.logging..").check(imported);
    for (Class<?> impure : Arrays.asList(System.class, Runtime.class, java.util.Random.class,
        java.util.Date.class)) {
      noClasses().should().dependOnClassesThat().haveFullyQualifiedName(impure.getName()).check(imported);
    }
  }

  /** 授撤决策应直接接收角色事实，不能要求外层先给出逐项授撤结论。 */
  @Test
  @DisplayName("TC-R38 授撤核心的公开输入不接收预先计算的授撤资格")
  void R38_assignmentBoundary() {
    assertEquals(Set.of(Set.class, RoleAssignments.Delegation.class, java.util.Map.class),
        Arrays.stream(RoleAssignments.Proposal.class.getRecordComponents())
            .map(java.lang.reflect.RecordComponent::getType).collect(Collectors.toSet()));
    assertEquals(Set.of(Integer.class, boolean.class, RoleAccess.Scope.class, Set.class),
        Arrays.stream(RoleAssignments.Role.class.getRecordComponents())
            .map(java.lang.reflect.RecordComponent::getType).collect(Collectors.toSet()));
    java.lang.reflect.ParameterizedType roles = Arrays.stream(
        RoleAssignments.Proposal.class.getRecordComponents())
        .filter(field -> field.getType() == java.util.Map.class)
        .map(field -> (java.lang.reflect.ParameterizedType) field.getGenericType())
        .findFirst().orElseThrow();
    assertEquals(RoleAssignments.Role.class, roles.getActualTypeArguments()[1]);
  }

  /** 主工程策略参数不得让 MVC 过滤器误以为存在响应式分流。 */
  @Test
  @DisplayName("TC-R38 独立入口拒绝主工程的策略配置")
  void R38_invalidStrategy() {
    for (String strategy : new String[] {"structured", "ddd", "fullpower", "unknown"}) {
      MockEnvironment environment = new MockEnvironment().withProperty("app.backend-strategy", strategy);
      assertThrows(IllegalArgumentException.class,
          () -> new ImportStrategySelector(environment));
    }
  }
}
