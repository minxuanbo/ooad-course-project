package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.api.configuration.dto.ApplicationConfigurationPlanDTO;
import com.municipal.rbaccore.infrastructure.configuration.JsonApplicationConfigurationCodec;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationConfiguration;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.DomainRuleViolation;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证应用接入资料、指纹、表单及地址配置的领域边界。 */
class R19ApplicationConfigurationMetadataBoundaryTest {
  /** 摘要失败时禁止发布，状态变化应改变指纹。 */
  @Test
  @DisplayName("TC-R19 序列化失败时拒绝生成配置指纹")
  void R19_FingerprintFailures() throws Exception {
    ObjectMapper broken = mock(ObjectMapper.class);
    when(broken.writeValueAsBytes(any()))
        .thenThrow(new JsonProcessingException("isolated-digest") {});
    ApplicationConfigurationPlan plan =
        new ApplicationConfigurationPlan("", null, null, List.of(), List.of(), List.of());
    assertThrows(
        IllegalStateException.class,
        () -> new JsonApplicationConfigurationCodec(broken).fingerprint(plan, List.of()));
    JsonApplicationConfigurationCodec codec = new JsonApplicationConfigurationCodec(new ObjectMapper());
    assertNotEquals(
        codec.fingerprint(plan, List.of("false")), codec.fingerprint(plan, List.of("true")));
  }

  /** 可空字段、两类HTTP协议及默认来源空项均有独立输入边界。 */
  @Test
  @DisplayName("TC-R19 入口地址不依赖浏览器完成校验")
  void R19_InputValueBoundaries() {
    for (String url :
        Arrays.asList(
            null, " ", "http://example.com", "https://example.com", "http:/missing-host")) {
      ApplicationConfigurationPlanDTO value =
          new ApplicationConfigurationPlanDTO(
              "a".repeat(64), url, "LOGIN", List.of(), List.of(), List.of());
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

  /** 领域对象拒绝缺少登录资格的配置。 */
  @Test
  @DisplayName("TC-R19 缺少登录资格拒绝保存")
  void R19_DomainConnectionInvariants() {
    ApplicationSystem application = new ApplicationSystem(2L, "example", "示例", true);
    ApplicationConfiguration.Configuration empty =
        new ApplicationConfiguration.Configuration(
            null, "LOGIN", List.of(), List.of(), List.of());
    ApplicationConfiguration state = new ApplicationConfiguration(application, empty, List.of());
    assertEquals(
        DomainRuleViolation.Rule.APPLICATION_CONFIGURATION_INVALID,
        assertThrows(DomainRuleViolation.class, () -> state.configure(empty)).rule());
  }

  /** 表单及映射原始列表不能修改领域中已经形成的配置快照。 */
  @Test
  @DisplayName("TC-R19 接入配置深层集合与调用者列表隔离")
  void R19_ConfigurationOwnsItsLists() {
    java.util.ArrayList<String> codes = new java.util.ArrayList<>(List.of("login"));
    ApplicationConfiguration.Grant grant = new ApplicationConfiguration.Grant(1L, codes);
    java.util.ArrayList<ApplicationConfiguration.Grant> grants =
        new java.util.ArrayList<>(List.of(grant));
    ApplicationConfiguration.Configuration configuration =
        new ApplicationConfiguration.Configuration(
            null, "login", List.of(), List.of(), grants);

    codes.clear();
    grants.clear();

    assertEquals(List.of("login"), configuration.roleGrants().getFirst().permissionCodes());
    assertThrows(UnsupportedOperationException.class, () -> configuration.roleGrants().clear());
  }
}
