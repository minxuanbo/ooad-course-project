package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/** 沿完整有效关联计算真实API，不依赖角色名称或客户端权限参数。 */
public interface ApiResourceJpaRepository
    extends JpaRepository<ApiResourceEntity, Long>, JpaSpecificationExecutor<ApiResourceEntity> {
  /** 接入快照读取同一应用完整API目录，关联主键保持稳定。 */
  List<ApiResourceEntity> findBySystemIdOrderByIdAsc(Long systemId);

  /** 目录范围、搜索和分页在数据库完成，输出关系在事务内加载。 */
  @Override
  @EntityGraph(attributePaths = "system")
  Page<ApiResourceEntity> findAll(
      Specification<ApiResourceEntity> specification, Pageable pageable);

  /** 权限和API均须属于同一个启用系统，多角色多权限按OR汇总去重。 */
  @Query(
      "select distinct a from RoleEntity r join r.permissions p join p.apis a where exists (select"
          + " u.id from UserEntity u where u.id=:userId and u.enabled=true) and r.id in :roleIds"
          + " and r.enabled=true and p.enabled=true and a.enabled=true and p.system.id=a.system.id"
          + " and a.system.enabled=true and a.system.connectionStatus=ConnectionStatus.CONNECTED"
          + " and a.system.code=:system")
  List<ApiResourceEntity> effectiveApis(Long userId, java.util.Set<Long> roleIds, String system);

  /** 仅投影已选角色的关联事实，启停和跨应用判断由调用策略完成。 */
  @Query("""
      select distinct a.httpMethod as routeMethod, a.pathTemplate as routePath, u.enabled as subjectEnabled,
          r.enabled as roleEnabled, p.enabled as permissionEnabled, a.enabled as routeEnabled,
          p.system.id as permissionSystemId, a.system.id as routeSystemId,
          a.system.enabled as applicationEnabled, a.system.connectionStatus as applicationStatus
      from UserEntity u, RoleEntity r join r.permissions p join p.apis a
      where u.id = :userId and r.id in :roleIds and a.system.code = :system
      """)
  List<RouteFacts> routeFacts(Long userId, Set<Long> roleIds, String system);

  /** 同一条权限至 API 关系的原始值，面向只读投影。 */
  interface RouteFacts {
    /** 登记的 HTTP 方法。 */
    String getRouteMethod();

    /** 服务端路由模板。 */
    String getRoutePath();

    /** 这一查询快照读到的账号启用状态。 */
    boolean getSubjectEnabled();

    /** 这一条来源角色的当前启用状态。 */
    boolean getRoleEnabled();

    /** 映射左端权限的当前启用状态。 */
    boolean getPermissionEnabled();

    /** 映射右端 API 的当前启用状态。 */
    boolean getRouteEnabled();

    /** 权限实际归属的应用编号。 */
    Long getPermissionSystemId();

    /** API 实际归属的应用编号。 */
    Long getRouteSystemId();

    /** API 所属应用的启用状态。 */
    boolean getApplicationEnabled();

    /** API 所属应用的当前接入状态。 */
    ConnectionStatus getApplicationStatus();
  }
}
