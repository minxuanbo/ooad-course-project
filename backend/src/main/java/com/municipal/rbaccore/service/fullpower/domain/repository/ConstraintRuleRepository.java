package com.municipal.rbaccore.service.fullpower.domain.repository;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule;
import java.util.List;
import java.util.Optional;

/** 授权规则聚合及其判定依赖的当前配置事实。 */
public interface ConstraintRuleRepository {
  /** 分页读取规则聚合。 */
  DomainPage<ConstraintRule> page(
      int page, int size, String keyword, ConstraintRule.Relation relation, String type);

  /** 返回按编号排序的全部已保存规则。 */
  List<ConstraintRule> all();

  /** 为锁后修改按编号定位已保存规则。 */
  Optional<ConstraintRule> find(Long id);

  /** 确认规则引用的主体类型所对应的成员均存在。 */
  boolean membersExist(ConstraintRule rule);

  /** 保存完整规则并回读持久化编号。 */
  ConstraintRule save(ConstraintRule rule);

  /** 只移除规则定义及其成员集合。 */
  void remove(ConstraintRule rule);
}
