package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import jakarta.persistence.EntityManager;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

  /** 一次查询整批工号和手机号索引，实体加载时照常验签，只回传命中的输入值。 */
  @Override
  public Set<String> occupiedIdentifiers(Set<String> identifiers) {
    if (identifiers.isEmpty()) return Set.of();
    List<String> indexes = identifiers.stream().map(protection::phoneIndex).toList();
    List<UserEntity> matches = entityManager.createQuery(
            "select u from UserEntity u where u.username in :names or u.phoneLookup in :indexes",
            UserEntity.class)
        .setParameter("names", identifiers)
        .setParameter("indexes", indexes)
        .getResultList();
    Set<String> occupied = new HashSet<>();
    for (UserEntity user : matches) {
      if (identifiers.contains(user.getUsername())) occupied.add(user.getUsername());
      if (user.getPhone() != null && identifiers.contains(user.getPhone())) occupied.add(user.getPhone());
    }
    return Set.copyOf(occupied);
  }
}
