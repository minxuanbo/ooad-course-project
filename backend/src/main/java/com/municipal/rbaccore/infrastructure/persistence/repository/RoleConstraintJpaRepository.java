package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleConstraintEntity;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

/** 维护授权约束定义并提供按规则编号稳定排序的全量校验输入。 */
public interface RoleConstraintJpaRepository extends JpaRepository<RoleConstraintEntity, Long> {
  /** 按名称子串、关系及注册编码组合过滤，先过滤再按编号分页，通配符按字面处理。 */
  @Query("""
      select r from RoleConstraintEntity r
      where locate(lower(:keyword), lower(r.name)) > 0
        and (:relation is null or r.relation = :relation)
        and (:type is null or r.type = :type)
      order by r.id
      """)
  Page<RoleConstraintEntity> search(String keyword, String relation, String type, Pageable pageable);

  /** 在同一查询读回成员，空规则集不触发关系快照读取。 */
  @EntityGraph(attributePaths = {"roleMembers", "permissionMembers"})
  List<RoleConstraintEntity> findAllByOrderByIdAsc();
}
