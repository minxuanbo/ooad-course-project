package com.municipal.rbaccore.r20;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.api.onboarding.dto.OnboardingCheckDTO;
import com.municipal.rbaccore.api.onboarding.dto.OnboardingPlanDTO;
import com.municipal.rbaccore.infrastructure.onboarding.JsonOnboardingCodec;
import com.municipal.rbaccore.infrastructure.onboarding.OperationMetadataJson;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationOnboarding;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证应用接入资料、指纹、表单及开放登录的领域边界。 */
class R20OnboardingMetadataBoundaryTest {
  /** 有效JSON也可能不符合条件角色结构，不能因此静默关闭全局门禁。 */
  @Test
  @DisplayName("TC-R20 条件角色元数据损坏保守拒绝，序列化失败不返回假摘要")
  void R20_MetadataAndFingerprintFailures() throws Exception {
    OperationMetadataJson json = new OperationMetadataJson(new ObjectMapper());
    assertEquals(List.of("a", "b"), json.read(json.write(List.of("b", "a"))));
    for (String invalid :
        List.of("broken", "null", "{}", "[null]", "[\"bad role\"]", "[\"a\",\"a\"]"))
      assertEquals(
          "DATA_CONFLICT",
          assertThrows(BusinessException.class, () -> json.read(invalid)).getCode());
    ObjectMapper broken = mock(ObjectMapper.class);
    when(broken.writeValueAsString(any()))
        .thenThrow(new JsonProcessingException("isolated-serialization") {});
    assertThrows(
        IllegalStateException.class, () -> new OperationMetadataJson(broken).write(List.of("a")));
    when(broken.writeValueAsBytes(any()))
        .thenThrow(new JsonProcessingException("isolated-digest") {});
    OnboardingPlan plan =
        new OnboardingPlan("", null, null, List.of(), List.of(), List.of(), List.of());
    assertThrows(
        IllegalStateException.class,
        () -> new JsonOnboardingCodec(broken).fingerprint(plan, List.of()));
    JsonOnboardingCodec codec = new JsonOnboardingCodec(new ObjectMapper());
    assertNotEquals(
        codec.fingerprint(plan, List.of("PENDING")), codec.fingerprint(plan, List.of("CONNECTED")));
  }

  /** 可空字段、两类HTTP协议及默认来源空项均有独立输入边界。 */
  @Test
  @DisplayName("TC-R20 可空凭据与入口DTO不依赖浏览器完成校验")
  void R20_InputValueBoundaries() {
    for (String account : Arrays.asList(null, "", " ", "tester"))
      for (String password : Arrays.asList(null, "", " ", "secret")) {
        boolean expected =
            (account == null || account.isBlank()) == (password == null || password.isBlank());
        assertEquals(
            expected, new OnboardingCheckDTO(null, account, password).isCredentialPairValid());
      }
    for (String url :
        Arrays.asList(
            null, " ", "http://example.com", "https://example.com", "http:/missing-host")) {
      OnboardingPlanDTO value =
          new OnboardingPlanDTO(
              "a".repeat(64), url, "LOGIN", List.of(), List.of(), List.of(), List.of());
      assertEquals(!"http:/missing-host".equals(url), value.isEntryUrlValid());
    }
    assertNotNull(
        new IdentityWebConfiguration(
                mock(ApplicationProfileJpaRepository.class),
                new String[] {"", "http://example.com"},
                "structured",
                false)
            .identityCors());
  }

  /** 领域对象也拒绝绕过应用服务连接停用或不完整配置。 */
  @Test
  @DisplayName("TC-R20 接入聚合连接行为保护停用和不完整配置")
  void R20_DomainConnectionInvariants() {
    ApplicationSystem application = new ApplicationSystem(2L, "example", "示例", true);
    ApplicationOnboarding.Configuration empty =
        new ApplicationOnboarding.Configuration(
            null, "LOGIN", List.of(), List.of(), List.of(), List.of());
    ApplicationOnboarding state = new ApplicationOnboarding(application, empty, List.of());
    assertEquals(
        DomainRuleViolation.Rule.ONBOARDING_INVALID,
        assertThrows(DomainRuleViolation.class, () -> state.configure(empty, true)).rule());
    ApplicationOnboarding disabled =
        new ApplicationOnboarding(application.revise(null, false, null), empty, List.of());
    assertEquals(
        DomainRuleViolation.Rule.ONBOARDING_INVALID,
        assertThrows(DomainRuleViolation.class, () -> disabled.configure(empty, true)).rule());
  }

  /** 表单及映射原始列表不能修改领域中已经形成的配置快照。 */
  @Test
  @DisplayName("TC-R20 接入配置深层集合与调用者列表隔离")
  void R20_ConfigurationOwnsItsLists() {
    java.util.ArrayList<String> codes = new java.util.ArrayList<>(List.of("login"));
    ApplicationOnboarding.Grant grant = new ApplicationOnboarding.Grant(1L, codes);
    java.util.ArrayList<ApplicationOnboarding.Grant> grants =
        new java.util.ArrayList<>(List.of(grant));
    ApplicationOnboarding.Configuration configuration =
        new ApplicationOnboarding.Configuration(
            null, "login", List.of(), List.of(), List.of(), grants);

    codes.clear();
    grants.clear();

    assertEquals(List.of("login"), configuration.roleGrants().getFirst().permissionCodes());
    assertThrows(UnsupportedOperationException.class, () -> configuration.roleGrants().clear());
  }
}
