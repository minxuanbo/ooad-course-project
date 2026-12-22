package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** 验证函数式工程的成员顺序不影响验签但撤掉一个授权会触发完整性拒绝。 */
class R44FunctionalMembershipIntegrityTest {
  /** 成员顺序不影响验签但撤掉一个授权会触发完整性拒绝。 */
  @Test
  @DisplayName("TC-R44 成员顺序不影响验签但撤掉一个授权会触发完整性拒绝")
  void R44_membershipIntegrity() {
    byte[] first = new byte[32];
    byte[] second = new byte[32];
    second[0] = 1;
    PersonnelProtection protection = new PersonnelProtection(new MockEnvironment()
        .withProperty("RBAC_PROTECTION_VERSION", "fixture")
        .withProperty("RBAC_PROTECTION_AES_KEY", Base64.getEncoder().encodeToString(first))
        .withProperty("RBAC_PROTECTION_HMAC_KEY", Base64.getEncoder().encodeToString(second)));
    String signature = protection.signMembership("user-roles", "u1", List.of(2L, 13L));
    assertDoesNotThrow(() ->
        protection.verifyMembership(signature, "user-roles", "u1", List.of(13L, 2L)));
    assertThrows(PersonnelDataException.class, () ->
        protection.verifyMembership(signature, "user-roles", "u1", List.of(2L)));
  }
}
