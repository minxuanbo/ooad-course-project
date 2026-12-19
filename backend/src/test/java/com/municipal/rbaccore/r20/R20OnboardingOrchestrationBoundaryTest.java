package com.municipal.rbaccore.r20;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.onboarding.OperationMetadataJson;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.application.onboarding.DddOnboardingService;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationOnboarding;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.ddd.domain.repository.OnboardingRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.functional.onboarding.FunctionalOnboardingService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import com.municipal.rbaccore.service.port.onboarding.*;
import com.municipal.rbaccore.service.port.resource.ConnectionStatus;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.service.structured.onboarding.StructuredOnboardingService;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 端口故障的纯技术分类，不替代真实MySQL事务与协议契约。 */
class R20OnboardingOrchestrationBoundaryTest {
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
    StructuredGlobalManagementAccess structuredAccess = mock(StructuredGlobalManagementAccess.class);
    when(structuredAccess.require("header")).thenReturn(actor);
    StructuredPersonnelAuthority authority = mock(StructuredPersonnelAuthority.class);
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
    StructuredOnboardingService structured =
        new StructuredOnboardingService(
            systems,
            mock(PermissionJpaRepository.class),
            mock(ApiResourceJpaRepository.class),
            roleRows,
            mock(ApplicationProfileJpaRepository.class),
            mock(ApiOperationJpaRepository.class),
            new OperationMetadataJson(new com.fasterxml.jackson.databind.ObjectMapper()),
            structuredAccess,
            authority,
            mock(ManagementAuthorization.class),
            codec,
            mock(OpenApiReader.class),
            probe);
    OnboardingRepository repository = mock(OnboardingRepository.class);
    ApplicationOnboarding.Configuration empty =
        new ApplicationOnboarding.Configuration(
            null, null, List.of(), List.of(), List.of(), List.of());
    when(repository.find(any()))
        .thenReturn(
            Optional.of(
                new ApplicationOnboarding(
                    new ApplicationSystem(
                        2L, "example", "示例", true, ApplicationSystem.Connection.PENDING),
                    empty,
                    List.of(
                        new ApplicationOnboarding.RoleOption(
                            3L, "employee", "员工", "SYSTEM_BUILTIN", true)))));
    ManagementAccessUseCase dddAccess = mock(ManagementAccessUseCase.class);
    when(dddAccess.require("header")).thenReturn(actor);
    UserRepository users = mock(UserRepository.class);
    Department root = new Department(1L, "HQ", "本部", null, Department.Type.HEADQUARTERS, false);
    Role admin = new Role(1L, "admin", "管理员", Role.ADMIN_LEVEL, true, Set.of());
    when(users.find(new User.Key(actor.id())))
        .thenReturn(Optional.of(new User(1L, "admin", "hash", "管理员", null, null,
            root, true, Set.of(admin))));
    DddOnboardingService ddd =
        new DddOnboardingService(
            repository,
            dddAccess,
            users,
            mock(ManagementAuthorization.class),
            null,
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
    FunctionalGlobalManagementAccess functionalAccess = mock(FunctionalGlobalManagementAccess.class);
    FunctionalPersonnelAuthority functionalAuthority = mock(FunctionalPersonnelAuthority.class);
    when(functionalAccess.require("header")).thenReturn(actor);
    when(functionalAuthority.level(actor)).thenReturn(5);
    FunctionalOnboardingService functional = new FunctionalOnboardingService(
        systems, mock(PermissionJpaRepository.class), mock(ApiResourceJpaRepository.class), roleRows,
        mock(ApplicationProfileJpaRepository.class), mock(ApiOperationJpaRepository.class),
        new OperationMetadataJson(new com.fasterxml.jackson.databind.ObjectMapper()),
        functionalAccess, functionalAuthority, mock(ManagementAuthorization.class),
        codec, mock(OpenApiReader.class), probe);
    OnboardingUseCase fullPower = FullPowerProbeFixture.service(actor, codec, probe);
    for (OnboardingUseCase service : List.of(structured, ddd, functional, fullPower)) {
      OnboardingReport report = service.check("header", 2L, desired, "tester", "secret");
      assertTrue(report.configurationValid(), report.errors().toString());
      assertEquals(
          List.of("FAIL", "FAIL", "PENDING"),
          report.protocolChecks().stream().map(OnboardingReport.Check::status).toList());
    }
    verify(structuredAccess).require("header");
    verify(dddAccess).require("header");
    verify(systems, times(2)).findById(2L);
    verify(repository).find(new ApplicationOnboarding.Key(2L));
    verify(repository, never()).findSystem(any());
  }
}
