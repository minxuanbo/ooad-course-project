package com.municipal.rbaccore.infrastructure.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import lombok.RequiredArgsConstructor;

/** 同步和响应式缓存共用的存储键及密文格式。 */
@RequiredArgsConstructor
public final class ProtectedCacheProjection {
  private final ObjectMapper mapper;
  private final PersonnelProtection protection;

  /** 缓存自身加入模式前缀，后缀由应用指定当前授权版本和作用域。 */
  public static String prefix(String namespace, String name) {
    return namespace + ":cache:" + name + ":protected:";
  }

  /** 按约定目标类型反序列化，并将密文绑定到完整存储键。 */
  public <T> T decode(String key, String sealed, Class<T> type) throws JsonProcessingException {
    return mapper.readValue(protection.decrypt(purpose(key), sealed), type);
  }

  /** 序列化并使用现行 AES-GCM 格式封装投影。 */
  public String encode(String key, Object value) throws JsonProcessingException {
    return protection.encrypt(purpose(key), mapper.writeValueAsString(value));
  }

  /** 用途包括版本、人员及应用，不能把一个键的值移动到其他作用域。 */
  private String purpose(String key) {
    return "redis-projection:" + key;
  }
}
