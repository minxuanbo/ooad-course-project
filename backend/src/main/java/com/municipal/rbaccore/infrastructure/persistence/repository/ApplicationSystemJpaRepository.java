package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** 系统目录按稳定编码定位，不把前端原型ID当成真实主键。 */
public interface ApplicationSystemJpaRepository
    extends JpaRepository<ApplicationSystemEntity, Long>,
        JpaSpecificationExecutor<ApplicationSystemEntity> {
  /** 按装配层提供的登记编码读取，包含可维护的待接入目录。 */
  java.util.List<ApplicationSystemEntity> findByCodeInOrderByIdAsc(java.util.Set<String> codes);

  /** 按稳定编码读取已登记应用，接入状态由调用方按具体用途校验。 */
  Optional<ApplicationSystemEntity> findByCode(String code);
}
