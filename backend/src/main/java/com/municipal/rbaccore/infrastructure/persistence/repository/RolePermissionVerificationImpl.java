package com.municipal.rbaccore.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

/** 与 RBAC2 复用同一份投影和直接权限签名校验。 */
@RequiredArgsConstructor
class RolePermissionVerificationImpl implements RolePermissionVerification {
  private final ConstraintRelationQueries relations;

  /** 校验可能影响候选计数的全部直接权限集合，包含没有权限的角色。 */
  @Override
  public void verifyCandidatePermissions() {
    relations.rolePermissions();
  }
}
