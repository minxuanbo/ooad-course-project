package com.municipal.rbaccore.infrastructure.persistence.repository;

/** 可授角色计数与分页前核对底层直接权限事实。 */
public interface RolePermissionVerification {
  /** 仅从当前快照读取成员及签名，不装配候选角色实体。 */
  void verifyCandidatePermissions();
}
