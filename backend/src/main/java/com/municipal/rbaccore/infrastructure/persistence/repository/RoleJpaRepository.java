package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** 角色查询在数据库执行筛选及分页，编码判重沿实际列排序规则。 */
public interface RoleJpaRepository
    extends JpaRepository<RoleEntity, Long>, JpaSpecificationExecutor<RoleEntity> {
  /** 当前页连同两种来源名称一次获取，避免每个角色额外读取所属部门或应用。 */
  @Override
  @org.springframework.data.jpa.repository.EntityGraph(
      attributePaths = {"ownerDepartment", "application"})
  org.springframework.data.domain.Page<RoleEntity> findAll(
      org.springframework.data.jpa.domain.Specification<RoleEntity> specification,
      org.springframework.data.domain.Pageable pageable);

  /** 软删除部门也必须检查所属角色，包含停用定义。 */
  boolean existsByOwnerDepartmentId(Long departmentId);

  /** 一次读取角色归属占用事实，包含停用定义，不装配人员或授权集合。 */
  @org.springframework.data.jpa.repository.Query(
      "select distinct r.ownerDepartment.id from RoleEntity r where r.ownerDepartment is not null")
  java.util.Set<Long> ownerDepartmentIds();

  /** 仅读取父关系编号，授权按当前员工有可能到达的编号装载相应角色。 */
  @org.springframework.data.jpa.repository.Query(
      "select r.id as childId, p.id as parentId from RoleEntity r join r.parents p")
  java.util.List<ParentLink> parentLinks();

  /** 继承关系只投影两端的稳定角色编号。 */
  interface ParentLink {
    /** 获得权限的一端。 */
    Long getChildId();

    /** 提供权限的一端。 */
    Long getParentId();
  }

  /** 批量读取有继承配置的角色和直接父关系，常规空图只执行一次轻量查询。 */
  @org.springframework.data.jpa.repository.Query(
      "select distinct r from RoleEntity r join fetch r.parents")
  java.util.List<RoleEntity> inheritanceRoots();

  /** 在同一授权快照装载候选所依赖的完整直接权限集合。 */
  @org.springframework.data.jpa.repository.Query(
      "select distinct r from RoleEntity r left join fetch r.permissions")
  java.util.List<RoleEntity> rolesForPermissionVerification();

  /** 在筛选和计数前检查直接集合，含按关联条件被过滤的角色。 */
  default void verifyCandidatePermissions() {
    for (RoleEntity role : rolesForPermissionVerification()) {
      role.getPermissions();
    }
  }

  /** 使用和唯一索引相同的列比较语义，避免Java大小写规则与MySQL分歧。 */
  boolean existsByCode(String code);
}
