package com.municipal.rbaccore.r13;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.municipal.rbaccore.service.fullpower.application.support.FullPowerAuthorizationSnapshotReader;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerDepartmentView;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerScope;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.shared.FullPowerOrganizationBoundaryFixture;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 缺少组织来源时拒绝返回身份和目录投影。 */
class R13FullPowerMissingRootTest extends FullPowerOrganizationBoundaryFixture {
  /** 来源未提供可信根或有效目录缺失请求的根时均按范围拒绝。 */
  @Test
  @DisplayName("TC-R13 无可信根时拒绝范围与身份投影，子树缺根时拒绝目录投影")
  void R13_deniesMissingRootBeforeReturningProjections() {
    OrganizationFacts incomplete = new OrganizationFacts(null, List.of(own));
    OrganizationRepository organizations = mock(OrganizationRepository.class);
    when(organizations.load()).thenReturn(incomplete);
    FullPowerScope scope = new FullPowerScope(organizations);
    assertThat(assertThrows(BusinessException.class, scope::facts).getCode())
        .isEqualTo("MANAGEMENT_SCOPE_DENIED");
    assertThat(
            assertThrows(
                    BusinessException.class,
                    () ->
                        FullPowerAuthorizationSnapshotReader.identityProjection(
                            leader, incomplete, Stream.empty()))
                .getCode())
        .isEqualTo("MANAGEMENT_SCOPE_DENIED");

    UserRepository users = mock(UserRepository.class);
    when(users.statistics(new OrganizationFacts.Scope(Set.of())))
        .thenReturn(new OrganizationFacts.Statistics(0, 0, List.of()));
    FullPowerDepartmentView view =
        new FullPowerDepartmentView(users, mock(ManagementAuthorization.class));
    assertThat(
            assertThrows(
                    BusinessException.class,
                    () -> view.build(leader, new OrganizationFacts(1L, List.of(own)), 1L))
                .getCode())
        .isEqualTo("MANAGEMENT_SCOPE_DENIED");
  }
}
