package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** 系统目录按稳定编码定位，不把前端原型ID当成真实主键。 */
public interface ApplicationSystemJpaRepository
    extends JpaRepository<ApplicationSystemEntity, Long>,
        JpaSpecificationExecutor<ApplicationSystemEntity> {
  /** 一次匹配所有已授登录编号，拒绝失效、跨应用或缺少必要映射的登录资格。 */
  @Query("""
      select distinct p.system.code from PermissionEntity p
      join ApplicationProfileEntity a on a.system = p.system and a.loginPermissionCode = p.code
      where p.id in :ids and p.enabled = true and p.system.enabled = true
        and (p.type <> API or p.apis is not empty)
        and not exists (select api.id from PermissionEntity other join other.apis api
          where other.id = p.id and (api.enabled = false or api.system <> p.system))
      """)
  Set<String> admittedApplications(Set<Long> ids);

  /** 先按本人可用应用和字面搜索词过滤，再按稳定顺序分页。 */
  @Query("""
      select s from ApplicationSystemEntity s where s.code in :codes
        and (locate(lower(:keyword), lower(s.name)) > 0 or locate(lower(:keyword), lower(s.code)) > 0)
      order by case when s.code = 'rbac' then 0 else 1 end, s.id
      """)
  Page<ApplicationSystemEntity> workbenchPage(Set<String> codes, String keyword, Pageable pageable);

  /** 按装配层提供的登记编码读取，包含可维护的停用目录。 */
  java.util.List<ApplicationSystemEntity> findByCodeInOrderByIdAsc(java.util.Set<String> codes);

  /** 按稳定编码读取已登记应用，启用状态由调用方按具体用途校验。 */
  Optional<ApplicationSystemEntity> findByCode(String code);

  /** 根锁内收集应用引用事实，所有计数均包含停用行。 */
  @Query(value = """
      SELECT (SELECT COUNT(*) FROM roles WHERE application_id=:id) AS presetCount,
             (SELECT COUNT(*) FROM api_resources WHERE system_id=:id) AS apiCount,
             (SELECT COUNT(*) FROM permissions WHERE system_id=:id) AS permissionCount,
             (SELECT COUNT(*) FROM permissions p JOIN application_profiles a
              ON a.system_id=p.system_id AND a.login_permission_code=p.code
              WHERE p.system_id=:id AND p.code='LOGIN' AND p.type='MENU'
                AND p.parent_id IS NULL AND p.enabled=1) AS loginCount,
             (SELECT COUNT(*) FROM permissions p JOIN role_permissions r ON r.permission_id=p.id
              WHERE p.system_id=:id) AS grantCount,
             (SELECT COUNT(*) FROM permissions p JOIN role_constraint_permissions c
              ON c.permission_id=p.id WHERE p.system_id=:id) AS ruleCount,
             (SELECT COUNT(*) FROM permissions p JOIN permission_apis m ON m.permission_id=p.id
              WHERE p.system_id=:id) AS mappingCount
      """, nativeQuery = true)
  Registration registration(Long id);

  /** 当前应用的配置及入向引用，交给各业务实现判断。 */
  interface Registration {
    /** 以本应用为来源的预置角色数。 */
    long getPresetCount();

    /** 已登记的接口数。 */
    long getApiCount();

    /** 所有权限数，包括登录资格。 */
    long getPermissionCount();

    /** 与应用资料匹配且仍为顶层登录项的数量。 */
    long getLoginCount();

    /** 授予任何角色的权限数。 */
    long getGrantCount();

    /** 约束引用数。 */
    long getRuleCount();

    /** 权限到接口的映射数。 */
    long getMappingCount();
  }

  /** 按应用编号清除登记时创建的入口资料。 */
  @Modifying
  @Query("delete from ApplicationProfileEntity a where a.systemId=:id")
  void deleteProfile(Long id);

  /** 清除独立登录权限，不扩展到任何业务权限。 */
  @Modifying
  @Query("delete from PermissionEntity p where p.system.id=:id and p.code='LOGIN'")
  void deleteLogin(Long id);

  /** 直接执行已核准的单条删除，外键冲突在当前仓储调用内报告。 */
  @Modifying
  @Query("delete from ApplicationSystemEntity a where a.id=:id")
  void deleteSystem(Long id);

  /** 按外键依赖顺序删除已核准的应用及附属行，在当前事务中检查约束。 */
  default void deleteRegistration(Long id) {
    deleteProfile(id);
    deleteLogin(id);
    deleteSystem(id);
  }
}
