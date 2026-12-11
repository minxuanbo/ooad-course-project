package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import jakarta.persistence.EntityManager;
import java.util.List;
import lombok.RequiredArgsConstructor;

/** 通过带密钥的精确索引定位手机号，查询参数不携带手机号原值。 */
@RequiredArgsConstructor
public class UserLoginLookupImpl implements UserLoginLookup {
  private final EntityManager entityManager;
  private final PersonnelProtection protection;

  /** 返回所有匹配行，包括一个工号命中另一人的手机号的情况。 */
  @Override
  public List<UserEntity> findByUsernameOrPhone(String username, String phone) {
    return entityManager.createQuery(
            "select u from UserEntity u where u.username = :username or u.phoneLookup = :phone",
            UserEntity.class)
        .setParameter("username", username)
        .setParameter("phone", protection.phoneIndex(phone))
        .getResultList();
  }
}
