package com.municipal.rbaccore.r09;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.ddd.application.department.DddDepartmentService;
import com.municipal.rbaccore.service.ddd.application.support.DddDepartmentView;
import com.municipal.rbaccore.service.ddd.application.support.DddRequestAccess;
import com.municipal.rbaccore.service.ddd.application.support.DddScope;
import com.municipal.rbaccore.service.ddd.application.support.DddWrite;
import com.municipal.rbaccore.service.ddd.application.user.DddUserManagementService;
import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.User;
import com.municipal.rbaccore.service.ddd.domain.repository.AuthorizationRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.OrganizationRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.RoleRepository;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.MaintenanceProtection;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import com.municipal.rbaccore.service.port.user.TransferUserCommand;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对人员停用、调动及关系变化。 */
class R09DddPersonnelTransferBoundaryTest {
  /** 范围预读和按ID读取之间出现墓碑时，不能把用户调入该部门。 */
  @Test
  @DisplayName("TC-R09 DDD部门只读预检不写入，调动遇到墓碑读取明确拒绝")
  void R09_readPreflightAndDeletedTransferTarget() {
    Department root = new Department(1L, "root", "根", null, Department.Type.HEADQUARTERS, false);
    Department child = new Department(2L, "child", "下级", 1L, Department.Type.DEPARTMENT, false);
    User admin =
        new User(
            1L,
            "admin",
            "encoded",
            "管理员",
            null,
            null,
            root,
            true,
            Set.of(new Role(1L, "base", "基础五级", 5, true, Set.of())));
    OrganizationRepository organizations = mock(OrganizationRepository.class);
    when(organizations.load()).thenReturn(new OrganizationFacts(1L, List.of(root, child)));
    when(organizations.find(new Department.Key(2L)))
        .thenReturn(
            Optional.of(new Department(2L, "child", "墓碑", 1L, Department.Type.DEPARTMENT, true)));
    UserRepository users = mock(UserRepository.class);
    when(users.find(new User.Key(1L))).thenReturn(Optional.of(admin));
    DddRequestAccess requests = mock(DddRequestAccess.class);
    when(requests.require("Bearer test")).thenReturn(new CurrentIdentity(1L, "admin", 1L));
    DddWrite writes =
        new DddWrite(
            mock(MaintenanceProtection.class), requests, mock(ManagementAccessUseCase.class));
    DddScope scope = new DddScope(organizations);
    DddDepartmentService departments =
        new DddDepartmentService(
            mock(AuthenticationUseCase.class),
            requests,
            writes,
            scope,
            mock(DddDepartmentView.class),
            organizations,
            users);
    assertDoesNotThrow(() -> departments.checkTarget("Bearer test", 2L, false));
    AuthorizationRepository authorization = mock(AuthorizationRepository.class);
    when(authorization.facts(new User.Key(1L)))
        .thenReturn(Optional.of(new AuthorizationFacts(admin, Set.of(1L))));
    DddUserManagementService personnel =
        new DddUserManagementService(
            () -> Set.of("rbac"),
            mock(AuthenticationUseCase.class),
            users,
            mock(RoleRepository.class),
            organizations,
            authorization,
            scope,
            requests,
            writes,
            mock(com.municipal.rbaccore.service.port.security.PasswordHashing.class));
    TransferUserCommand command = new TransferUserCommand();
    command.setDepartmentId(2L);
    assertEquals(
        "MANAGEMENT_SCOPE_DENIED",
        assertThrows(BusinessException.class, () -> personnel.move("Bearer test", 1L, command))
            .getCode());
    verify(users, never()).save(any());
  }
}
