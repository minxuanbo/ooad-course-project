package com.municipal.rbaccore.service.fullpower.domain.model.constraint;

import java.util.Set;

/** 可扩展的领域规则行为，与 HTTP 和持久化无关。 */
public interface ConstraintRuleType {
  /** 类型的稳定编码及可编辑参数描述。 */
  Description description();

  /** 判定规则定义是否具备本类型要求的字段。 */
  boolean accepts(ConstraintRule rule);

  /** 判断一个完整配置集合是否满足规则。 */
  boolean permits(ConstraintRule rule, Set<Long> members);

  /** 说明注册规则的参数能力，不传递具体端点。 */
  record Description(String code, String name, boolean bounds, boolean prerequisites) {}
}
