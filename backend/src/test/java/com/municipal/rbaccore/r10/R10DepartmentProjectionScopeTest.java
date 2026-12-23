package com.municipal.rbaccore.r10;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.support.DddDepartmentView;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.shared.DepartmentProjectionFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对部门树投影与任职节点的一致性。 */
class R10DepartmentProjectionScopeTest extends DepartmentProjectionFixture {
  /** 可见树缺少本人节点时不能返回空成功，更不能显示其他部门。 */
  @Test
  @DisplayName("TC-R10 组织事实缺少本人节点时拒绝构造部门树")
  void R10_missingOwnDepartmentRejectsProjection() {
    UserRepository users = mock(UserRepository.class);
    when(users.statistics(any())).thenReturn(new OrganizationFacts.Statistics(0, 0, List.of()));
    ManagementAuthorization authorization = mock(ManagementAuthorization.class);
    User actor = person(new Department(9L, "missing", "未读取到", null, Department.Type.DEPARTMENT, false), 3);
    assertEquals("MANAGEMENT_SCOPE_DENIED", assertThrows(BusinessException.class,
        () -> new DddDepartmentView(users, authorization).build(actor,
            new OrganizationFacts(1L, List.of(root, child)))).getCode());
    verifyNoInteractions(authorization);
  }
}
