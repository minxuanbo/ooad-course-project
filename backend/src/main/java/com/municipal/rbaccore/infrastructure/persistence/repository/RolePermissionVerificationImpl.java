package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import jakarta.persistence.EntityManager;
import java.util.Optional;

/** 与 RBAC2 复用同一份投影和直接权限签名校验。 */
class RolePermissionVerificationImpl implements RolePermissionVerification {
  private final ConstraintRelationQueries relations;

  /** 使用仓储扫描可用的底层依赖，使离线导入也能独立装配角色仓储。 */
  RolePermissionVerificationImpl(EntityManager entityManager, PersonnelProtection protection) {
    this.relations = new ConstraintRelationQueries(entityManager, protection, Optional.empty());
  }

  /** 校验可能影响候选计数的全部直接权限集合，包含没有权限的角色。 */
  @Override
  public void verifyCandidatePermissions() {
    relations.rolePermissions();
  }
}
