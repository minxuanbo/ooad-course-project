package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** 校验启动配置拒绝和运行期密钥不一致，所有密钥仅为测试数据。 */
class R44ProtectionConfigurationTest {
  /** 缺失配置、无效编码和密钥复用都应拒绝。 */
  @Test
  @DisplayName("TC-R44 无效配置和密钥复用拒绝启动")
  void R44_RejectsBadConfiguration() {
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(new MockEnvironment()));
    MockEnvironment duplicate = settings(key(1), key(1));
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(duplicate));
    MockEnvironment invalid = settings(key(1), "invalid-key");
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(invalid));
  }

  /** 另一把合法格式的密钥不能解密或通过认证。 */
  @Test
  @DisplayName("TC-R44 错误的合法长度密钥拒绝受保护记录")
  void R44_RejectsWrongKeys() {
    PersonnelProtection original = new PersonnelProtection(settings(key(1), key(2)));
    PersonnelProtection replacement = new PersonnelProtection(settings(key(3), key(4)));
    String ciphertext = original.encrypt("personnel-name", "虚构姓名");
    String signature = original.sign("user-info", "r44-key-test", List.of("fixture"));

    assertThrows(PersonnelDataException.class,
        () -> replacement.decrypt("personnel-name", ciphertext));
    assertThrows(PersonnelDataException.class,
        () -> replacement.verify(signature, "user-info", "r44-key-test", List.of("fixture")));
  }

  /** 在内存中构造与启动环境同格式的测试配置。 */
  private MockEnvironment settings(String aes, String mac) {
    return new MockEnvironment()
        .withProperty("RBAC_PROTECTION_VERSION", "fixture")
        .withProperty("RBAC_PROTECTION_AES_KEY", aes)
        .withProperty("RBAC_PROTECTION_HMAC_KEY", mac);
  }

  /** 使用固定可区分的测试字节，不接触本机部署密钥。 */
  private String key(int value) {
    byte[] bytes = new byte[32];
    bytes[0] = (byte) value;
    return Base64.getEncoder().encodeToString(bytes);
  }
}
