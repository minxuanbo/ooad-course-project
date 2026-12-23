package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

/** 校验启动配置拒绝和运行期密钥不一致，所有密钥仅为测试数据。 */
class R37ProtectionConfigurationTest {
  /** 缺失配置、无效编码和密钥复用都应拒绝。 */
  @Test
  @DisplayName("TC-R37 无效配置和密钥复用拒绝启动")
  void R37_RejectsBadConfiguration() {
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(new MockEnvironment()));
    MockEnvironment shortKey = settings(Base64.getEncoder().encodeToString(new byte[31]), key(2));
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(shortKey));
    MockEnvironment duplicate = settings(key(1), key(1));
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(duplicate));
    MockEnvironment invalid = settings(key(1), "invalid-key");
    assertThrows(IllegalStateException.class, () -> new PersonnelProtection(invalid));
  }

  /** 另一把合法格式的密钥不能解密或通过认证。 */
  @Test
  @DisplayName("TC-R37 错误的合法长度密钥拒绝受保护记录")
  void R37_RejectsWrongKeys() {
    PersonnelProtection original = new PersonnelProtection(settings(key(1), key(2)));
    PersonnelProtection replacement = new PersonnelProtection(settings(key(3), key(4)));
    String ciphertext = original.encrypt("personnel-name", "虚构姓名");
    String signature = original.sign("user-info", "r38-key-test", List.of("fixture"));

    assertThrows(PersonnelDataException.class,
        () -> replacement.decrypt("personnel-name", ciphertext));
    assertThrows(PersonnelDataException.class,
        () -> replacement.verify(signature, "user-info", "r38-key-test", List.of("fixture")));
  }

  /** 版本不同、数据截断或缺失签名都不能被当作有效记录。 */
  @Test
  @DisplayName("TC-R37 拒绝错误密文版本、截断数据和缺失签名")
  void R37_RejectsIncompleteProtectedValues() {
    PersonnelProtection protection = new PersonnelProtection(settings(key(1), key(2)));
    String ciphertext = protection.encrypt("personnel-name", "虚构姓名");
    assertThrows(PersonnelDataException.class,
        () -> protection.decrypt("personnel-name", ciphertext.replace("fixture.", "other.")));
    assertThrows(PersonnelDataException.class, () -> protection.decrypt("personnel-name", "fixture.AA=="));
    assertThrows(PersonnelDataException.class,
        () -> protection.verify(null, "user-info", "r38", List.of("fixture")));
  }

  /** 提供者不可用时防止写入未保护的字段、索引或集合。 */
  @Test
  @DisplayName("TC-R37 标准算法提供者故障统一拒绝保护操作")
  void R37_ProviderFailureStopsWrites() {
    PersonnelProtection protection = new PersonnelProtection(settings(key(1), key(2)));
    try (MockedStatic<Cipher> cipher = mockStatic(Cipher.class)) {
      cipher.when(() -> Cipher.getInstance("AES/GCM/NoPadding")).thenThrow(new NoSuchAlgorithmException());
      assertThrows(PersonnelDataException.class, () -> protection.encrypt("personnel-name", "虚构姓名"));
    }
    try (MockedStatic<Mac> mac = mockStatic(Mac.class)) {
      mac.when(() -> Mac.getInstance("HmacSHA256")).thenThrow(new NoSuchAlgorithmException());
      assertThrows(PersonnelDataException.class, () -> protection.phoneIndex("001"));
      assertThrows(PersonnelDataException.class,
          () -> protection.signMembership(UserEntity.ROLE_FACT, "r38", List.of(1L)));
    }
  }

  /** 未持久化实体可以撤回临时关联，重复操作保持空集。 */
  @Test
  @DisplayName("TC-R37 新建人员和角色在持久化前可重复撤回关联")
  void R37_TransientMembershipRemovalIsIdempotent() {
    UserEntity user = new UserEntity("r38", "encoded", "虚构姓名", new DepartmentEntity("d", "部门"), true);
    RoleEntity role = new RoleEntity("reader", "读者");
    PermissionEntity read = new PermissionEntity(
        new ApplicationSystemEntity("test", "测试系统"), "read", "读取", PermissionType.MENU);
    user.assignRole(role);
    role.grantPermission(read);
    for (int attempt = 0; attempt < 2; attempt++) {
      user.removeRole(role);
      role.revokePermission(read);
      assertTrue(user.getRoles().isEmpty());
      assertTrue(role.getPermissions().isEmpty());
    }
  }

  /** 模拟 JPA 加载只读资料后直接删除，必须先核对尚未读取的成员集合。 */
  @Test
  @DisplayName("TC-R37 删除前拒绝与签名不符的空集合，匹配签名才可继续")
  void R37_VerifiesUnloadedMembershipBeforeRemoval() {
    PersonnelProtection protection = new PersonnelProtection(settings(key(1), key(2)));
    UserEntity.ProtectionListener users = new UserEntity.ProtectionListener(protection);
    RoleEntity.ProtectionListener roles = new RoleEntity.ProtectionListener(protection);
    DepartmentEntity department = new DepartmentEntity("d", "部门");
    ReflectionTestUtils.setField(department, "id", 1L);
    UserEntity user = new UserEntity("r38", "encoded", "虚构姓名", department, true);
    RoleEntity role = new RoleEntity("reader", "读者");
    users.synchronize(user);
    users.verify(user);
    roles.attach(role);
    ReflectionTestUtils.setField(user, "rolesSignature",
        protection.signMembership(UserEntity.ROLE_FACT, user.getUsername(), List.of(1L)));
    ReflectionTestUtils.setField(role, "permissionsSignature",
        protection.signMembership(RoleEntity.PERMISSION_FACT, role.getCode(), List.of(2L)));
    assertThrows(PersonnelDataException.class, () -> users.verifyBeforeRemoval(user));
    assertThrows(PersonnelDataException.class, () -> roles.verifyBeforeRemoval(role));
    ReflectionTestUtils.setField(user, "rolesSignature",
        protection.signMembership(UserEntity.ROLE_FACT, user.getUsername(), List.of()));
    ReflectionTestUtils.setField(role, "permissionsSignature",
        protection.signMembership(RoleEntity.PERMISSION_FACT, role.getCode(), List.of()));
    assertDoesNotThrow(() -> users.verifyBeforeRemoval(user));
    assertDoesNotThrow(() -> roles.verifyBeforeRemoval(role));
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
