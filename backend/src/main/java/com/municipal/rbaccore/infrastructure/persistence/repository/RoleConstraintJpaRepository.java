package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleConstraintEntity;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** 维护授权约束定义并提供按规则编号稳定排序的全量校验输入。 */
public interface RoleConstraintJpaRepository extends JpaRepository<RoleConstraintEntity, Long> {
  /** 在同一查询读回成员，空规则集不触发关系快照读取。 */
  @EntityGraph(attributePaths = {"roleMembers", "permissionMembers"})
  List<RoleConstraintEntity> findAllByOrderByIdAsc();
}
