package com.municipal.rbaccore.r21;

import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.fullpower.application.onboarding.FullPowerOnboardingService;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationOnboarding;
import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import com.municipal.rbaccore.service.fullpower.domain.repository.OnboardingRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.onboarding.*;
import com.municipal.rbaccore.service.port.security.*;
import java.util.List;
import java.util.Optional;

/** 与其他实现使用相同初始角色、目录和诊断返回值的接入夹具。 */
final class FullPowerProbeFixture {
  private FullPowerProbeFixture() {}

  /** 还原已登记但仍待接入的满血模型，三种实现使用同一探针响应。 */
  static FullPowerOnboardingService service(
      CurrentIdentity actor, OnboardingCodec codec, IdentityProtocolProbe probe) {
    ManagementAccessUseCase access = mock(ManagementAccessUseCase.class);
    when(access.require("header")).thenReturn(actor);
    OnboardingRepository repository = mock(OnboardingRepository.class);
    UserRepository accounts = mock(UserRepository.class);
    User admin = mock(User.class);
    when(admin.enabled()).thenReturn(true);
    when(admin.level()).thenReturn(5);
    when(accounts.find(new User.Key(actor.id()))).thenReturn(Optional.of(admin));
    when(repository.find(new ApplicationOnboarding.Key(2L)))
        .thenReturn(
            Optional.of(
                new ApplicationOnboarding(
                    new ApplicationSystem(
                        2L, "example", "示例", true, ApplicationSystem.Connection.PENDING),
                    new ApplicationOnboarding.Configuration(
                        null, null, List.of(), List.of(), List.of(), List.of()),
                    List.of(
                        new ApplicationOnboarding.RoleOption(
                            3L, "employee", "员工", "SYSTEM_BUILTIN", true)))));
    return new FullPowerOnboardingService(
        repository,
        access,
        accounts,
        mock(ManagementAuthorization.class),
        null,
        codec,
        mock(OpenApiReader.class),
        probe);
  }
}
