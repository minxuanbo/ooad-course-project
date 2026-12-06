package com.municipal.rbaccore.service.port.user;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 新增员工命令与HTTP DTO分离，口令只在服务端一次性哈希，不进入结果或日志。 */
@Getter
@Setter
@NoArgsConstructor
public class CreateUserCommand {
  private String username;
  private String name;
  private Long departmentId;
  private String password;
  private String phone;
  private String position;
}
