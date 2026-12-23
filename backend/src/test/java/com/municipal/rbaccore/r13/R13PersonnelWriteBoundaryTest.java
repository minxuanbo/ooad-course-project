package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.api.user.dto.UserCreateDTO;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.port.user.*;
import com.municipal.rbaccore.shared.PersonnelWriteFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 核对新增员工标识处理及人员写操作锁后遇到的目标变化。 */
class R13PersonnelWriteBoundaryTest extends PersonnelWriteFixture {
  private static final String USER_LIST = "/api/users";

  /** 空必填字段留给校验器处理，空白手机号视作未提供。 */
  @Test
  @DisplayName("TC-R13 新增员工的姓名、工号和手机号规范化")
  void R13_normalizeInputBeforeValidation() {
    UserCreateDTO dto = new UserCreateDTO();
    dto.setUsername(" 001 ");
    dto.setName(" 员工 ");
    dto.setPhone(" 010 ");
    assertEquals("001", dto.getUsername());
    assertEquals("员工", dto.getName());
    assertEquals("010", dto.getPhone());
    dto.setUsername(null);
    dto.setName(null);
    dto.setPhone("  ");
    assertNull(dto.getUsername());
    assertNull(dto.getName());
    assertNull(dto.getPhone());
    dto.setPhone(null);
    assertNull(dto.getPhone());
  }

  /** 同一员工可复用一个登录标识，不得把自己与自己判为冲突。 */
  @Test
  @DisplayName("TC-R13 三策略忽略空白手机号，允许手机号与本人工号相同")
  void R13_phoneIsOptionalAndCanMatchOwnUsername() {
    when(encoder.encode("test-password")).thenReturn("encoded");
    when(departments.getReferenceById(2L)).thenReturn(child);
    when(users.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    List<UserManagementUseCase> services = personnelServices();
    for (String phone : List.of("  ", "001")) {
      for (UserManagementUseCase service : services) {
        UserWithRolesResult saved = service.create(HEADER, newEmployee(phone));
        assertEquals("001", saved.getUsername());
        assertEquals("员工", saved.getName());
        assertEquals(2L, saved.getDepartmentId());
        assertTrue(saved.getEnabled());
        assertTrue(saved.getRoleIds().isEmpty());
      }
    }
    verify(users, times(services.size() * 2)).findByUsernameOrPhone("001", "001");
    verify(users, never()).findByUsernameOrPhone("", "");
    ArgumentCaptor<UserEntity> rows = ArgumentCaptor.forClass(UserEntity.class);
    verify(users, times(services.size() * 2)).saveAndFlush(rows.capture());
    List<UserEntity> writes = rows.getAllValues();
    assertTrue(writes.subList(0, services.size()).stream().allMatch(user -> user.getPhone() == null));
    assertTrue(writes.subList(services.size(), writes.size()).stream().allMatch(user -> "001".equals(user.getPhone())));
  }

  /** 目录仍含旧记录，按编号装载发现目标已删除，不得写入人员。 */
  @Test
  @DisplayName("TC-R13 三策略新增人员拒绝已删除的部门")
  void R13_creationRejectsRetiredDepartment() {
    retireTarget();
    for (UserManagementUseCase service : personnelServices()) {
      assertCode("MANAGEMENT_SCOPE_DENIED", () -> service.create(HEADER, newEmployee(null)));
    }
    verifyNoInteractions(encoder);
    verify(users, never()).saveAndFlush(any());
  }

  /** 同一登录标识由服务统一查重，命令可直接携带空白手机号。 */
  private CreateUserCommand newEmployee(String phone) {
    when(requests.operation()).thenReturn(new RequestContext.Operation("POST", USER_LIST));
    CreateUserCommand command = new CreateUserCommand();
    command.setUsername("001");
    command.setName("员工");
    command.setPhone(phone);
    command.setPassword("test-password");
    command.setDepartmentId(2L);
    return command;
  }
}
