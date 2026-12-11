package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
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
  private final PersonnelProtection protection;

  /** 所有直接授予，包含停用人员及角色的保留关系。 */
  @Override
  public Map<Long, Set<Long>> userRoles() {
    return verifiedLinks(
        "select u.id, r.id, u.username, u.rolesSignature from UserEntity u left join u.roles r"
            + " order by u.id, r.id",
        UserEntity.ROLE_FACT);
  }

  /** 角色的直接权限集合。 */
  @Override
  public Map<Long, Set<Long>> rolePermissions() {
    return verifiedLinks(
        "select r.id, p.id, r.code, r.permissionsSignature from RoleEntity r left join r.permissions p"
            + " order by r.id, p.id",
        RoleEntity.PERMISSION_FACT);
  }

  /** RBAC1 配置图中的直接父关系。 */
  @Override
  public Map<Long, Set<Long>> roleParents() {
    return links("select r.id, p.id from RoleEntity r join r.parents p order by r.id, p.id");
  }

  /** 核验投影视角的完整直接关系，左联结保留零成员和被删空的主体。 */
  private Map<Long, Set<Long>> verifiedLinks(String query, String purpose) {
    List<Object[]> rows = entityManager.createQuery(query, Object[].class).getResultList();
    Map<Long, Set<Long>> memberships = new LinkedHashMap<>();
    Map<Long, Object[]> owners = new LinkedHashMap<>();
    for (Object[] row : rows) {
      Long id = (Long) row[0];
      owners.putIfAbsent(id, row);
      Set<Long> members = memberships.computeIfAbsent(id, ignored -> new LinkedHashSet<>());
      if (row[1] instanceof Long member) members.add(member);
    }
    memberships.forEach((id, members) -> {
      Object[] owner = owners.get(id);
      protection.verifyMembership((String) owner[3], purpose, (String) owner[2], members);
    });
    return memberships;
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
