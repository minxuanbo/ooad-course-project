package com.municipal.rbaccore.r20;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.onboarding.OperationMetadataJson;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.onboarding.*;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.functional.onboarding.FunctionalOnboardingService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 端口故障的纯技术分类，不替代真实MySQL事务与协议契约。 */
class R20FunctionalOnboardingOrchestrationBoundaryTest {
  /** 待接入只把明确403分类为PENDING，分类和校验共用一次读取的配置。 */
  @Test
  @DisplayName("TC-R20 待接入协议失败按实际状态分类，不能把网络或口令错误当成预期拒绝")
  void R20_ProbeStatusClassification() {
    ApplicationSystemJpaRepository systems = mock(ApplicationSystemJpaRepository.class);
    ApplicationSystemEntity row = new ApplicationSystemEntity("example", "示例");
    ReflectionTestUtils.setField(row, "id", 2L);
    row.setConnectionStatus(ConnectionStatus.PENDING);
    when(systems.findById(2L)).thenReturn(Optional.of(row));
    CurrentIdentity actor = new CurrentIdentity(1L, "admin", 1L);
    FunctionalGlobalManagementAccess functionalAccess = mock(FunctionalGlobalManagementAccess.class);
    when(functionalAccess.require("header")).thenReturn(actor);
    FunctionalPersonnelAuthority authority = mock(FunctionalPersonnelAuthority.class);
    when(authority.level(actor)).thenReturn(5);
    OnboardingCodec codec = mock(OnboardingCodec.class);
    when(codec.fingerprint(any(), any())).thenReturn("fingerprint");
    IdentityProtocolProbe probe = mock(IdentityProtocolProbe.class);
    List<OnboardingReport.Check> failure =
        List.of(
            new OnboardingReport.Check("NETWORK", "FAIL", "网络失败", null),
            new OnboardingReport.Check("LOGIN", "FAIL", "口令拒绝", 401),
            new OnboardingReport.Check("LOGIN", "FAIL", "待接入拒绝", 403));
    when(probe.run(any(), any(), any())).thenReturn(failure);
    RoleJpaRepository roleRows = mock(RoleJpaRepository.class);
    FunctionalOnboardingService functional =
        new FunctionalOnboardingService(
            systems,
            mock(PermissionJpaRepository.class),
            mock(ApiResourceJpaRepository.class),
            roleRows,
            mock(ApplicationProfileJpaRepository.class),
            mock(ApiOperationJpaRepository.class),
            new OperationMetadataJson(new com.fasterxml.jackson.databind.ObjectMapper()),
            functionalAccess,
            authority,
            mock(ManagementAuthorization.class),
            codec,
            mock(OpenApiReader.class),
            probe);
    // 配置校验仍使用真实策略，只在技术端口注入无状态故障。
    com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity role =
        new com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity("employee", "员工");
    ReflectionTestUtils.setField(role, "id", 3L);
    when(roleRows.findAll(any(org.springframework.data.domain.Sort.class)))
        .thenReturn(List.of(role));
    OnboardingPlan desired =
        new OnboardingPlan(
            "fingerprint",
            null,
            "LOGIN",
            List.of(),
            List.of(new OnboardingPlan.Permission("LOGIN", "登录", "BUTTON", null, true, List.of())),
            List.of(),
            List.of(new OnboardingPlan.Grant(3L, List.of("LOGIN"))));
    OnboardingReport report = functional.check("header", 2L, desired, "tester", "secret");
    assertTrue(report.configurationValid(), report.errors().toString());
    assertEquals(
        List.of("FAIL", "FAIL", "PENDING"),
        report.protocolChecks().stream().map(OnboardingReport.Check::status).toList());
    verify(functionalAccess).require("header");
    verify(systems).findById(2L);
  }
}
