package com.municipal.rbaccore.infrastructure.cache;

import com.municipal.rbaccore.service.port.cache.AuthorizationVersion;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.stereotype.Component;

/** 在调用方的 MySQL 快照中读取授权版本，Redis 仅保存带版本的投影。 */
@Component
@DependsOnDatabaseInitialization
public class CacheVersionStore implements AuthorizationVersion {
  private final EntityManager entityManager;
  private final boolean enabled;

  /** 缓存停用的运行实例无需读取版本行。 */
  public CacheVersionStore(
      EntityManager entityManager,
      @Value("${app.cache.enabled:false}")
      boolean enabled) {
    this.entityManager = entityManager;
    this.enabled = enabled;
  }

  /** 在接受请求前发现开启缓存但尚未建好版本表的实例。 */
  @PostConstruct
  void verifyEnabledDatabase() {
    if (enabled) {
      try {
        current();
      } catch (PersistenceException exception) {
        throw new IllegalStateException("开启授权缓存前请使用完整首次建库 SQL 初始化数据库", exception);
      }
    }
  }

  /** 与授权事实一起使用同一个只读快照；数据库写事务回滚时版本也回滚。 */
  @Override
  public String current() {
    if (!enabled) {
      return null;
    }
    return (String) entityManager.createNativeQuery(
        "SELECT version FROM authorization_cache_state WHERE id=1").getSingleResult();
  }
}
