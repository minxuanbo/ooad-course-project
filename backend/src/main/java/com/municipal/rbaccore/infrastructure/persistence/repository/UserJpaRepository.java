package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/** 用户持久化；两个登录字段使用相同的二进制字符比较规则。 */
public interface UserJpaRepository
    extends JpaRepository<UserEntity, Long>, JpaSpecificationExecutor<UserEntity>, UserLoginLookup {

  /** 保持数据库顺序与范围，姓名解密后按字面搜索并对匹配结果分页。 */
  default Page<UserEntity> searchPersonnel(
      Specification<UserEntity> scope, String keyword, Pageable page) {
    if (keyword == null || keyword.isEmpty()) {
      long count = count(scope);
      if (page.getOffset() >= count) return new PageImpl<>(List.of(), page, count);
      return findAll(scope, page);
    }
    String literal = keyword.toLowerCase(Locale.ROOT);
    List<UserEntity> matches = findAll(scope, page.getSort()).stream()
        .filter(user -> user.getName().toLowerCase(Locale.ROOT).contains(literal)
            || user.getUsername().toLowerCase(Locale.ROOT).contains(literal))
        .toList();
    if (page.getOffset() >= matches.size()) return new PageImpl<>(List.of(), page, matches.size());
    int start = Math.toIntExact(page.getOffset());
    int end = (int) Math.min((long) start + page.getPageSize(), matches.size());
    return new PageImpl<>(matches.subList(start, end), page, matches.size());
  }

  /** 一次加载范围内待匹配的身份及所属部门。 */
  @Override
  @EntityGraph(attributePaths = "department")
  List<UserEntity> findAll(Specification<UserEntity> specification, Sort sort);

  /** 范围内启用人员聚合，不载入人员实体。 */
  long countByDepartmentIdInAndEnabledTrue(List<Long> ids);

  /** 部门删除需要同时包含启用和停用人员。 */
  boolean existsByDepartmentId(Long departmentId);

  /** 检查当前任职部门的所有现有分配，包含停用员工。 */
  boolean existsByDepartmentIdAndRolesId(Long departmentId, Long roleId);

  /** 包含停用员工及角色，保护可能经过父角色的已保存关联。 */
  boolean existsByDepartmentIdAndRolesIdIn(Long departmentId, java.util.Set<Long> roleIds);

  /** 范围内按部门聚合全部人员，不在浏览器或Service下载万人后统计。 */
  @Query(
      "select u.department.id,count(u) from UserEntity u where u.department.id in :ids group by"
          + " u.department.id")
  List<Object[]> departmentCounts(List<Long> ids);

  /** 一次读取当前页的角色摘要，避免逐人员加载角色造成N+1。 */
  @EntityGraph(attributePaths = "roles")
  @Query("select distinct u from UserEntity u where u.id in :ids")
  List<UserEntity> withRoles(List<Long> ids);

  /** 数据库完成范围、搜索、计数和分页，并在事务内加载输出所需部门。 */
  @Override
  @EntityGraph(attributePaths = "department")
  Page<UserEntity> findAll(Specification<UserEntity> specification, Pageable pageable);

  /** 首次批量授权一次加载人员、部门和已有角色，避免万人逐个查询。 */
  @EntityGraph(attributePaths = {"roles", "department"})
  @Query("select distinct u from UserEntity u")
  List<UserEntity> findAllForBootstrap();

  /** 最后管理员保护只核对已核实根下有效人员，仍按实际权限集合逐人计算。 */
  List<UserEntity> findByDepartmentIdAndEnabledTrue(Long departmentId);

  /** JPA结构校验不覆盖排序规则，读取实际元数据防止导入判重与登录查询不一致。 */
  @Query(
      value =
          "SELECT count(*) FROM information_schema.columns WHERE table_schema=DATABASE()"
              + " AND table_name='users' AND column_name IN ('username','phone_lookup')"
              + " AND collation_name='utf8mb4_0900_bin'",
      nativeQuery = true)
  long countBinaryLoginColumns();
}
