package com.municipal.rbaccore.r23;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.api.onboarding.dto.OnboardingPlanDTO;
import com.municipal.rbaccore.infrastructure.onboarding.JsonOnboardingCodec;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证应用接入资料、指纹、表单及地址配置的领域边界。 */
class R23FunctionalOnboardingMetadataBoundaryTest {
  /** 摘要失败时禁止发布，状态变化应改变指纹。 */
  @Test
  @DisplayName("TC-R23 序列化失败时拒绝生成配置指纹")
  void R23_FingerprintFailures() throws Exception {
    ObjectMapper broken = mock(ObjectMapper.class);
    when(broken.writeValueAsBytes(any()))
        .thenThrow(new JsonProcessingException("isolated-digest") {});
    OnboardingPlan plan =
        new OnboardingPlan("", null, null, List.of(), List.of(), List.of());
    assertThrows(
        IllegalStateException.class,
        () -> new JsonOnboardingCodec(broken).fingerprint(plan, List.of()));
    JsonOnboardingCodec codec = new JsonOnboardingCodec(new ObjectMapper());
    assertNotEquals(
        codec.fingerprint(plan, List.of("false")), codec.fingerprint(plan, List.of("true")));
  }

  /** 可空字段、两类HTTP协议及默认来源空项均有独立输入边界。 */
  @Test
  @DisplayName("TC-R23 入口地址不依赖浏览器完成校验")
  void R23_InputValueBoundaries() {
    for (String url :
        Arrays.asList(
            null, " ", "http://example.com", "https://example.com", "http:/missing-host")) {
      OnboardingPlanDTO value =
          new OnboardingPlanDTO(
              "a".repeat(64), url, "LOGIN", List.of(), List.of(), List.of());
      assertEquals(!"http:/missing-host".equals(url), value.isEntryUrlValid());
    }
    assertNotNull(
        new IdentityWebConfiguration(
                mock(ApplicationProfileJpaRepository.class),
                new String[] {"", "http://example.com"},
                "functional",
                false)
            .identityCors());
  }
}
