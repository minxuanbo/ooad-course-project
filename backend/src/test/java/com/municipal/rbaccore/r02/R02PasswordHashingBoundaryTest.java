package com.municipal.rbaccore.r02;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.security.BCryptPasswordHashing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** R02 密码校验收到无效输入时应返回匹配失败，不向业务层抛出底层异常。 */
class R02PasswordHashingBoundaryTest {
  /** 密码为 null 或内容错误时均返回 false，正确密码仍能匹配真实的 BCrypt 摘要。 */
  @Test
  @DisplayName("TC-R02 空值和错误密码均匹配失败，正确密码匹配成功")
  void R02_IllegalRawPasswordFailsClosed() {
    BCryptPasswordHashing hashing = new BCryptPasswordHashing(new BCryptPasswordEncoder(4));
    String encoded = hashing.encode("test-password");
    assertFalse(hashing.matches(null, encoded));
    assertTrue(hashing.matches("test-password", encoded));
    assertFalse(hashing.matches("other-password", encoded));
  }
}
