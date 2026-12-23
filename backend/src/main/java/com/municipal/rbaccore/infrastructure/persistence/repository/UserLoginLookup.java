package com.municipal.rbaccore.infrastructure.persistence.repository;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import java.util.List;
import java.util.Set;

/** 登录标识查询端口，保留跨工号和手机号的全部命中。 */
public interface UserLoginLookup {
  /** 数据库按工号或手机号索引精确定位，调用方处理歧义。 */
  List<UserEntity> findByUsernameOrPhone(String username, String phone);

  /** 同一批标识同时匹配工号和手机号，返回已被占用的输入值。 */
  Set<String> occupiedIdentifiers(Set<String> identifiers);
}
