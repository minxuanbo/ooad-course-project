package com.municipal.rbaccore.service.port.error;

import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway.Names;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import java.util.Map;
import java.util.Set;
import lombok.Getter;

/** 携带失败事务的配置事实，便于统一翻译冲突；不在回滚后重新查询。 */
@Getter
public final class ConstraintConflict extends BusinessException {
  private final Definition rule;
  private final Long subject;
  private final Map<Long, Set<Long>> sources;
  private final Names names;

  /** 来源按角色编号分组，成员是该来源贡献的角色或权限。 */
  public ConstraintConflict(
      Definition rule, Long subject, Map<Long, Set<Long>> sources, Names names) {
    super(409, "RBAC_CONSTRAINT_VIOLATION", "授权配置不符合规则「" + rule.name() + "」");
    this.rule = rule;
    this.subject = subject;
    this.sources = Map.copyOf(sources);
    this.names = names;
  }
}
