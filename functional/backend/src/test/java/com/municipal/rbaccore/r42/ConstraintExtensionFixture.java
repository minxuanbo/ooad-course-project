package com.municipal.rbaccore.r42;

import com.municipal.rbaccore.service.functional.constraint.FunctionalConstraintType;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import java.util.List;
import java.util.Set;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** 新类型只需要提供对应策略的实现和注册方式。 */
@TestConfiguration(proxyBeanMethods = false)
class ConstraintExtensionFixture {
  /** 函数式外壳用同一公共请求契约注册新的纯决策。 */
  @Bean
  FunctionalConstraintType functionalOdd() {
    return new FunctionalConstraintType(
        new RoleConstraintUseCase.Type("PICK_ODD", "奇数组合", true, false),
        rule -> rule.requiredIds().isEmpty(),
        (rule, members) -> oddOrAbsent(rule.memberIds(), members, rule.minimum() != null));
  }

  /** 测试夹具共享扩展期望，生产处理器仍各自实现。 */
  private boolean oddOrAbsent(List<Long> group, Set<Long> members, boolean nonempty) {
    long size = group.stream().filter(members::contains).count();
    return (!nonempty && size == 0) || size % 2 == 1;
  }
}
