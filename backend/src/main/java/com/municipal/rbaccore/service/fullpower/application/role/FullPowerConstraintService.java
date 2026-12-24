package com.municipal.rbaccore.service.fullpower.application.role;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerWrite;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.Role;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.fullpower.domain.repository.ConstraintRuleRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 维护授权规则聚合并协调锁后验证。 */
@Service
@RequiredArgsConstructor
@Transactional
class FullPowerConstraintService implements RoleConstraintUseCase {
  private final ConstraintRuleRepository rules;
  private final ConstraintMembershipGateway directory;
  private final UserRepository users;
  private final ManagementAccessUseCase access;
  private final FullPowerWrite writes;
  private final FullPowerConstraintValidator validator;

  /** 核对实际操作和当前五级资格，不读取未经授权的请求内容。 */
  @Override
  public void checkAccess(String header) {
    requireAdministrator(access.require(header));
  }

  /** 仅有当前路由权限的可信根五级维护人员可读。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public Page list(
      String header, int page, int size, String keyword, Relation relation, String typeCode) {
    checkAccess(header);
    DomainPage<ConstraintRule> result = rules.page(page, size, keyword,
        relation == null ? null : ConstraintRule.Relation.valueOf(relation.name()), typeCode);
    List<Rule> items = result.items().stream().map(this::view).toList();
    return new Page(items,
        validator.descriptions().stream().map(
            type -> new Type(type.code(), type.name(), type.bounds(), type.prerequisites())).toList(),
        result.total(), directory.names(items.stream().map(Rule::definition).toList()));
  }

  /** 在根锁内核对管理员、完整规则、成员归属，再保存整个聚合。 */
  @Override
  public Saved save(String header, Long id, Definition definition) {
    return writes.globalAsActor(header, actor -> {
      requireAdministrator(actor);
      if (id != null && existing(id).scope() != ConstraintRule.Scope.ALL && !definition.scopeSpecified()) {
        throw BusinessException.bad("INVALID_ARGUMENT", "该规则限定了适用范围，请刷新后重新选择范围");
      }
      if (!directory.scopeTargetsExist(definition)) {
        throw BusinessException.bad("INVALID_ARGUMENT", "适用范围包含不存在的对象，请刷新后重新选择");
      }
      ConstraintRule rule = new ConstraintRule(
          id, definition.name(), ConstraintRule.Relation.valueOf(definition.relation().name()),
          definition.type(), definition.memberIds(), definition.requiredIds(),
          definition.minimum(), definition.maximum(),
          ConstraintRule.Scope.valueOf(definition.scope().name()), definition.scopeIds());
      validator.validateDefinition(rule);
      if (!rules.membersExist(rule)) {
        throw BusinessException.bad("INVALID_ARGUMENT", "约束成员不存在或关系类型不匹配");
      }
      Rule saved = view(rules.save(rule));
      return new Saved(saved, directory.names(List.of(saved.definition())));
    });
  }

  /** 移除规则只改变约束目录，原授予可继续使用。 */
  @Override
  public void remove(String header, Long id) {
    writes.globalAsActor(header, actor -> {
      requireAdministrator(actor);
      rules.remove(existing(id));
      return null;
    });
  }

  /** 通过领域人员的有效基础级别判断维护资格。 */
  private void requireAdministrator(CurrentIdentity actor) {
    if (users.find(new User.Key(actor.id())).orElseThrow(BusinessException::unauthorized).level()
        != Role.ADMIN_LEVEL) {
      throw BusinessException.scopeDenied();
    }
  }

  /** 不存在的规则仅在授权后返回。 */
  private ConstraintRule existing(Long id) {
    return rules.find(id).orElseThrow(
        () -> new BusinessException(404, "RESOURCE_NOT_FOUND", "授权约束不存在"));
  }

  /** 转换领域方向及原配置供共享 HTTP 层输出。 */
  private Rule view(ConstraintRule rule) {
    return new Rule(rule.id(), validator.definition(rule));
  }
}
