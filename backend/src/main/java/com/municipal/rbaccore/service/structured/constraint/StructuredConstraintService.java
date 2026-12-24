package com.municipal.rbaccore.service.structured.constraint;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleConstraintEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.PermissionJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleConstraintJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 使用 JPA 事务脚本管理两类关系约束。 */
@Service
@RequiredArgsConstructor
@Transactional
class StructuredConstraintService implements RoleConstraintUseCase {
  private final RoleConstraintJpaRepository rules;
  private final ConstraintMembershipGateway directory;
  private final RoleJpaRepository roles;
  private final PermissionJpaRepository permissions;
  private final StructuredGlobalManagementAccess access;
  private final StructuredPersonnelAuthority authority;
  private final StructuredConstraintValidator validator;

  /** 核对实际操作和当前五级资格，不读取未经授权的请求内容。 */
  @Override
  public void checkAccess(String header) {
    requireLevel(authority.level(access.require(header)));
  }

  /** 分页和类型清单同一请求返回，只允许有实际权限的可信根五级维护人员。 */
  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public Page list(
      String header, int page, int size, String keyword, Relation relation, String type) {
    checkAccess(header);
    boolean overflow = (long) page * size > Integer.MAX_VALUE;
    org.springframework.data.domain.Page<RoleConstraintEntity> result =
        rules.search(keyword, relation == null ? null : relation.name(), type,
            overflow ? PageRequest.of(0, 1) : PageRequest.of(page, size));
    List<Rule> items = overflow ? List.of() : result.getContent().stream().map(this::view).toList();
    return new Page(items, validator.types(), result.getTotalElements(),
        directory.names(items.stream().map(Rule::definition).toList()));
  }

  /** 根锁后重验资格、成员与写后快照。 */
  @Override
  public Saved save(String header, Long id, Definition definition) {
    return access.writeAsActor(header, actor -> {
      requireLevel(authority.level(actor));
      RoleConstraintEntity row = id == null ? new RoleConstraintEntity() : existing(id);
      validator.validateDefinition(definition);
      if (id != null && !Scope.ALL.name().equals(row.getScope()) && !definition.scopeSpecified()) {
        throw BusinessException.bad("INVALID_ARGUMENT", "该规则限定了适用范围，请刷新后重新选择范围");
      }
      if (!directory.scopeTargetsExist(definition)) {
        throw BusinessException.bad("INVALID_ARGUMENT", "适用范围包含不存在的对象，请刷新后重新选择");
      }
      Map<Long, Boolean> members = new LinkedHashMap<>();
      definition.memberIds().forEach(member -> members.put(member, false));
      definition.requiredIds().forEach(member -> members.put(member, true));
      boolean roleMembers = definition.relation() == Relation.USER_ROLE;
      int found = roleMembers
          ? roles.findAllById(members.keySet()).size() : permissions.findAllById(members.keySet()).size();
      if (found != members.size()) {
        throw BusinessException.bad("INVALID_ARGUMENT", "约束成员不存在或关系类型不匹配");
      }
      row.replace(definition.name().strip(), definition.relation().name(), definition.type(),
          definition.minimum(), definition.maximum(), roleMembers ? members : Map.of(),
          roleMembers ? Map.of() : members, definition.scope().name(), definition.scopeIds());
      Rule saved = view(rules.save(row));
      return new Saved(saved, directory.names(List.of(saved.definition())));
    });
  }

  /** 按编号撤销约束，根锁内保留原有授权记录。 */
  @Override
  public void remove(String header, Long id) {
    access.writeAsActor(header, actor -> {
      requireLevel(authority.level(actor));
      rules.delete(existing(id));
      return null;
    });
  }

  /** 应用管理员上下文需要有效五级，不能仅依赖路由授权。 */
  private void requireLevel(int level) {
    if (level != 5) {
      throw BusinessException.scopeDenied();
    }
  }

  /** 只在通过全局鉴权后暴露未知规则状态。 */
  private RoleConstraintEntity existing(Long id) {
    return rules.findById(id).orElseThrow(
        () -> new BusinessException(404, "RESOURCE_NOT_FOUND", "授权约束不存在"));
  }

  /** 回读实体保留稳定编号和定义。 */
  private Rule view(RoleConstraintEntity row) {
    return new Rule(row.getId(), StructuredConstraintValidator.definition(row));
  }
}
