package com.municipal.rbaccore.api.auth;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.auth.dto.ChangePasswordDTO;
import com.municipal.rbaccore.api.auth.dto.LoginDTO;
import com.municipal.rbaccore.api.auth.dto.WorkbenchQueryDTO;
import com.municipal.rbaccore.api.auth.vo.EffectivePermissionsMapping;
import com.municipal.rbaccore.api.auth.vo.EffectivePermissionsVO;
import com.municipal.rbaccore.api.auth.vo.IdentityVO;
import com.municipal.rbaccore.api.auth.vo.LoginVO;
import com.municipal.rbaccore.api.auth.vo.MeVO;
import com.municipal.rbaccore.api.auth.vo.WorkbenchVO;
import com.municipal.rbaccore.service.port.auth.AuthenticationUseCase;
import com.municipal.rbaccore.service.port.auth.ChangePasswordCommand;
import com.municipal.rbaccore.service.port.auth.LoginCommand;
import com.municipal.rbaccore.service.port.auth.LoginResult;
import com.municipal.rbaccore.service.port.auth.WorkbenchQuery;
import com.municipal.rbaccore.service.port.auth.WorkbenchResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 认证和本人查询沿共享契约，只做格式校验及DTO与用例模型映射。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {
  private final AuthenticationUseCase service;

  /** 工号或手机号共用一个账号输入；失败不会产生成功身份。 */
  @PostMapping("/auth/login")
  public LoginVO login(
  @Valid
  @RequestBody
  LoginDTO dto) {
    LoginResult result = service.login(CloneFactory.copy(new LoginCommand(), dto));
    LoginVO view = CloneFactory.copy(new LoginVO(), result);
    view.setUser(CloneFactory.copy(new IdentityVO(), result.getUser()));
    return view;
  }

  /** 保留退出的既有行为，不新增认证机制。 */
  @PostMapping("/auth/logout")
  public void logout(
  @RequestHeader(value = "Authorization", required = false)
  String header) {
    service.logout(header);
  }

  /** 本人查询只要求有效身份，不要求人员管理权限。 */
  @GetMapping("/me")
  public MeVO me(
  @RequestHeader(value = "Authorization", required = false)
  String header) {
    return new MeVO(CloneFactory.copy(new IdentityVO(), service.me(header)));
  }

  /** 本人入口不接受人员编号，也不开放审计管理接口。 */
  @GetMapping("/me/workbench")
  public WorkbenchVO workbench(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @Valid
      @ModelAttribute
      WorkbenchQueryDTO dto) {
    WorkbenchResult result = service.workbench(header, CloneFactory.copy((WorkbenchQuery) null, dto));
    return new WorkbenchVO(
        result.position(),
        result.applications().stream()
            .map(entry -> CloneFactory.copy((WorkbenchVO.EntryVO) null, entry)).toList(),
        result.total(), result.page(), result.size(),
        result.recent().stream()
            .map(visit -> CloneFactory.copy((WorkbenchVO.VisitVO) null, visit)).toList(),
        result.previousLogin() == null ? null
            : CloneFactory.copy((WorkbenchVO.PreviousVO) null, result.previousLogin()),
        result.historyAvailable());
  }

  /** 跨已登记应用返回本人直接有效权限及来源角色，不补导航祖先。 */
  @GetMapping("/me/permissions")
  public EffectivePermissionsVO permissions(
      @RequestHeader(value = "Authorization", required = false)
      String header) {
    return EffectivePermissionsMapping.view(service.myPermissions(header));
  }

  /** 从管理会话确定本人，确认值在 DTO 校验后丢弃。 */
  @PutMapping("/me/password")
  public void changePassword(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @Valid
      @RequestBody
      ChangePasswordDTO dto) {
    service.changePassword(header, CloneFactory.copy(new ChangePasswordCommand(), dto));
  }
}
