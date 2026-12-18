package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
        and p.system.connectionStatus = ConnectionStatus.CONNECTED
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

  /** 按装配层提供的登记编码读取，包含可维护的待接入目录。 */
  java.util.List<ApplicationSystemEntity> findByCodeInOrderByIdAsc(java.util.Set<String> codes);

  /** 按稳定编码读取已登记应用，接入状态由调用方按具体用途校验。 */
  Optional<ApplicationSystemEntity> findByCode(String code);
}
