package com.municipal.rbaccore.service.port.identity;

import com.municipal.rbaccore.service.port.auth.LoginCommand;
import java.util.List;

/** 老师已有统一身份协议的用例边界，不承载课程业务操作。 */
public interface ApplicationIdentityUseCase {
  /** 凭据通过且当前具备该应用有效授权后签发应用受众令牌。 */
  ApplicationLoginResult login(LoginCommand command, String system);

  /** 每次按当前账号、角色、系统和映射重新导出协议权限。 */
  ApplicationIdentityResult current(String header);

  /** 查询当前菜单或按钮权限，未知协议码返回false。 */
  boolean allowed(String header, String code);

  /** 具有本应用身份查询API权限者才能查询最小身份信息。 */
  ApplicationUserResult user(String header, Long id);

  /** 销毁当前外部应用令牌，不依赖剩余业务授权且不撤销其他会话。 */
  void logout(String header);

  /** 按当前组织范围逐层读取目录，外部协议页号从1开始。 */
  ApplicationDirectoryPage<ApplicationDepartmentResult> departments(
      String header, Long parentId, String keyword, int page, int pageSize);

  /** 只读取目标部门直属人员，鉴权、范围及最小字段均由服务端确定。 */
  ApplicationDirectoryPage<ApplicationDepartmentUserResult> departmentUsers(
      String header, Long departmentId, String keyword, int page, int pageSize);

  /** 按当前受众列出可使用的后端全局 API 短码。 */
  List<String> apiPermissions(String header);

  /** 按当前应用登记的 API 权限短码检查授权，未知编码拒绝。 */
  boolean apiAllowed(String header, String operationId);
}
