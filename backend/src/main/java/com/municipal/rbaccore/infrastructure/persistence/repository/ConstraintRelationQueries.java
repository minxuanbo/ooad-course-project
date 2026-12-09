package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway;
import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 从调用方事务投影实际配置关系，查询联结表时纳入已修改的托管集合。 */
@Repository
@RequiredArgsConstructor
public class ConstraintRelationQueries implements ConstraintMembershipGateway {
  private final EntityManager entityManager;

  /** 所有直接授予，包含停用人员及角色的保留关系。 */
  @Override
  public Map<Long, Set<Long>> userRoles() {
    return links("select u.id, r.id from UserEntity u left join u.roles r order by u.id, r.id");
  }

  /** 角色的直接权限集合。 */
  @Override
  public Map<Long, Set<Long>> rolePermissions() {
    return links("select r.id, p.id from RoleEntity r left join r.permissions p order by r.id, p.id");
  }

  /** RBAC1 配置图中的直接父关系。 */
  @Override
  public Map<Long, Set<Long>> roleParents() {
    return links("select r.id, p.id from RoleEntity r join r.parents p order by r.id, p.id");
  }

  /** 保持规则错误中的首个冲突主体可复现。 */
  private Map<Long, Set<Long>> links(String query) {
    List<Object[]> rows = entityManager.createQuery(query, Object[].class).getResultList();
    Map<Long, Set<Long>> result = new LinkedHashMap<>();
    for (Object[] row : rows) {
      Set<Long> members = result.computeIfAbsent((Long) row[0], ignored -> new LinkedHashSet<>());
      if (row[1] instanceof Long member) {
        members.add(member);
      }
    }
    return result;
  }
}
