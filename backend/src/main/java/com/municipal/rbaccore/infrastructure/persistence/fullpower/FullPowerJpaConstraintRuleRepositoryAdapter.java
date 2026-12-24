package com.municipal.rbaccore.infrastructure.persistence.fullpower;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleConstraintEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleConstraintJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule.Relation;
import com.municipal.rbaccore.service.fullpower.domain.repository.ConstraintRuleRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

/** 将约束持久化行与关系事实还原为领域对象。 */
@Repository
@RequiredArgsConstructor
class FullPowerJpaConstraintRuleRepositoryAdapter implements ConstraintRuleRepository {
  private final RoleConstraintJpaRepository rules;
  private final RoleJpaRepository roles;
  private final PermissionJpaRepository permissions;

  /** 分页顺序由稳定规则编号确定。 */
  @Override
  public DomainPage<ConstraintRule> page(
      int page, int size, String keyword, Relation relation, String type) {
    boolean overflow = (long) page * size > Integer.MAX_VALUE;
    Page<RoleConstraintEntity> result = rules.search(keyword, relation == null ? null : relation.name(),
        type, overflow ? PageRequest.of(0, 1) : PageRequest.of(page, size));
    if (overflow) {
      return new DomainPage<>(page, size, result.getTotalElements(), List.of());
    }
    return new DomainPage<>(page, size, result.getTotalElements(),
        result.getContent().stream().map(this::domain).toList());
  }

  /** 读取供写后校验的完整规则。 */
  @Override
  public List<ConstraintRule> all() {
    return rules.findAllByOrderByIdAsc().stream().map(this::domain).toList();
  }

  /** 不在适配器解释领域的不存在错误。 */
  @Override
  public Optional<ConstraintRule> find(Long id) {
    return rules.findById(id).map(this::domain);
  }

  /** 核对当前关系对应的真实成员，异类编号不代替当前目录。 */
  @Override
  public boolean membersExist(ConstraintRule rule) {
    Set<Long> ids = members(rule).keySet();
    int count = rule.relation() == Relation.USER_ROLE
        ? roles.findAllById(ids).size() : permissions.findAllById(ids).size();
    return count == ids.size();
  }

  /** 保存领域规则，持久化映射按其关系方向选择外键表。 */
  @Override
  public ConstraintRule save(ConstraintRule rule) {
    RoleConstraintEntity entity =
        rule.id() == null ? new RoleConstraintEntity() : rules.findById(rule.id()).orElseThrow();
    Map<Long, Boolean> members = members(rule);
    boolean roleRelation = rule.relation() == Relation.USER_ROLE;
    entity.replace(rule.name(), rule.relation().name(), rule.type(), rule.minimum(), rule.maximum(),
        roleRelation ? members : Map.of(), roleRelation ? Map.of() : members,
        rule.scope().name(), rule.scopeIds());
    return domain(rules.save(entity));
  }

  /** 数据库从属成员随规则移除。 */
  @Override
  public void remove(ConstraintRule rule) {
    rules.deleteById(rule.id());
  }

  /** 编号排序保证稳定回读，成员角色与必需角色保持区分。 */
  private ConstraintRule domain(RoleConstraintEntity entity) {
    Relation relation = Relation.valueOf(entity.getRelation());
    Map<Long, Boolean> members = relation == Relation.USER_ROLE
        ? entity.getRoleMembers() : entity.getPermissionMembers();
    return new ConstraintRule(entity.getId(), entity.getName(), relation, entity.getType(),
        ids(members, false), ids(members, true), entity.getMinimum(), entity.getMaximum(),
        ConstraintRule.Scope.valueOf(entity.getScope()), entity.getScopeIds().stream().sorted().toList());
  }

  /** 映射指定集合的全部编号。 */
  private List<Long> ids(Map<Long, Boolean> members, boolean required) {
    return members.entrySet().stream().filter(entry -> entry.getValue() == required)
        .map(Map.Entry::getKey).sorted().toList();
  }

  /** 合并经校验的成员与依赖，供外键存储。 */
  private Map<Long, Boolean> members(ConstraintRule rule) {
    Map<Long, Boolean> result = new LinkedHashMap<>();
    rule.memberIds().forEach(id -> result.put(id, false));
    rule.requiredIds().forEach(id -> result.put(id, true));
    return result;
  }
}
