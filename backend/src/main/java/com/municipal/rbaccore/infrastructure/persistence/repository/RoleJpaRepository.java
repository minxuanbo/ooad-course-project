package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** 角色查询在数据库执行筛选及分页，编码判重沿实际列排序规则。 */
public interface RoleJpaRepository
    extends JpaRepository<RoleEntity, Long>, JpaSpecificationExecutor<RoleEntity>, RolePermissionVerification {
  /** 当前页连同两种来源名称一次获取，避免每个角色额外读取所属部门或应用。 */
  @Override
  @org.springframework.data.jpa.repository.EntityGraph(
      attributePaths = {"ownerDepartment", "application"})
  org.springframework.data.domain.Page<RoleEntity> findAll(
      org.springframework.data.jpa.domain.Specification<RoleEntity> specification,
      org.springframework.data.domain.Pageable pageable);

  /** 软删除部门也必须检查所属角色，包含停用定义。 */
  boolean existsByOwnerDepartmentId(Long departmentId);

  /** 部门删除能力还须检查被指定为约束范围的节点，避免留下失效规则。 */
  @org.springframework.data.jpa.repository.Query(value = """
      SELECT owner_department_id FROM roles WHERE owner_department_id IS NOT NULL
      UNION
      SELECT s.subject_id FROM role_constraint_scopes s
      JOIN role_constraints c ON c.id=s.constraint_id WHERE c.scope_kind='DEPARTMENT'
      """, nativeQuery = true)
  java.util.Set<Long> deletionBlockedDepartmentIds();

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

  /** 使用和唯一索引相同的列比较语义，避免Java大小写规则与MySQL分歧。 */
  boolean existsByCode(String code);

  /** 根锁内已核验直接权限签名和全部引用。仅删除角色本身，由外键拒绝残留引用。 */
  @org.springframework.data.jpa.repository.Modifying
  @org.springframework.data.jpa.repository.Query(value = "DELETE FROM roles WHERE id=:id", nativeQuery = true)
  void deleteUnreferenced(Long id);

  /** 查询完整角色引用，不因人员、角色停用而忽略持有或继承。 */
  @org.springframework.data.jpa.repository.Query(value = """
      SELECT (SELECT COUNT(*) FROM user_roles WHERE role_id=:id) AS holderCount,
             (SELECT COUNT(*) FROM role_inheritance
              WHERE role_id=:id OR parent_role_id=:id) AS inheritanceCount,
             (SELECT COUNT(*) FROM role_constraint_roles WHERE role_id=:id)
             + (SELECT COUNT(*) FROM role_constraint_scopes s
                JOIN role_constraints c ON c.id=s.constraint_id
                WHERE c.relation_kind='ROLE_PERMISSION' AND s.subject_id=:id) AS ruleCount
      """, nativeQuery = true)
  References references(Long id);

  /** 角色本身之外的关系事实。 */
  interface References {
    /** 直接持有员工数。 */
    long getHolderCount();

    /** 以该角色为任一端的父子关系数。 */
    long getInheritanceCount();

    /** 授权约束引用数。 */
    long getRuleCount();
  }
}
