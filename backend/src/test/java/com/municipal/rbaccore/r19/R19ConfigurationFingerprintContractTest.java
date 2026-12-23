package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.configuration.JsonApplicationConfigurationCodec;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 主工程和独立函数式工程共用的配置指纹契约。 */
class R19ConfigurationFingerprintContractTest {
  /** 序列化失败时拒绝生成指纹，参与校验的状态变化时指纹必须变化。 */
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
}
