package com.municipal.rbaccore.r15;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.api.user.dto.UserCreateDTO;
import com.municipal.rbaccore.service.port.user.CreateUserCommand;
import com.municipal.rbaccore.shared.FunctionalOrganizationFixture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** 核对新增员工时的登录标识校验。 */
class R15FunctionalCreateIdentifiersTest extends FunctionalOrganizationFixture {
  /** 空手机号与同人同号只查一次且拒绝已删除部门。 */
  @Test
  @DisplayName("TC-R15 空手机号与同人同号只查一次且拒绝已删除部门")
  void R15_createIdentifiers() {
    UserCreateDTO dto = new UserCreateDTO();
    dto.setName(null);
    dto.setUsername(null);
    dto.setPhone(null);
    assertNull(dto.getName());
    assertNull(dto.getUsername());
    assertNull(dto.getPhone());
    CreateUserCommand command = new CreateUserCommand();
    command.setDepartmentId(2L);
    command.setUsername("13800001234");
    command.setName("新员工");
    command.setPassword("unit-test-password");
    when(encoder.encode(command.getPassword())).thenReturn("encoded");
    when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("conflict"));
    for (String phone : List.of(" ", command.getUsername())) {
      command.setPhone(phone);
      assertCode("DATA_CONFLICT", () -> personnel.create(HEADER, command));
    }
    verify(users, times(2)).findByUsernameOrPhone(command.getUsername(), command.getUsername());
    child.setDeleted(true);
    assertCode("MANAGEMENT_SCOPE_DENIED", () -> personnel.create(HEADER, command));
    verify(users, times(2)).saveAndFlush(any());
  }
}
