package com.municipal.rbaccore.api.role;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.role.dto.RoleParentsDTO;
import com.municipal.rbaccore.api.role.vo.RoleHierarchyVO;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.service.port.role.RoleHierarchyResult;
import com.municipal.rbaccore.service.port.role.RoleHierarchyUseCase;
import com.municipal.rbaccore.service.port.security.Managed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 角色继承的 HTTP 适配和报文字段校验。 */
@RestController
@RequestMapping("/api/roles/{id}/parents")
@Managed
@RequiredArgsConstructor
public class RoleHierarchyController {
  private final RoleHierarchyUseCase service;

  /** 读取直接父角色及全体可达角色定义。 */
  @GetMapping
  public RoleHierarchyVO parents(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id) {
    return view(service.parents(header, id));
  }

  /** 整体替换直接父集合，校验失败保留当前配置。 */
  @PutMapping
  public RoleHierarchyVO replaceParents(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id,
      @Valid
      @RequestBody
      RoleParentsDTO dto) {
    return view(service.replaceParents(header, id, dto.getIds()));
  }

  /** 显式映射集合元素，单项字段由生成映射器构造。 */
  private RoleHierarchyVO view(RoleHierarchyResult result) {
    return new RoleHierarchyVO(
        result.roleId(),
        result.parents().stream()
            .map(parent -> CloneFactory.copy((RoleHierarchyVO.Parent) null, parent))
            .toList(),
        result.ancestors().stream()
            .map(parent -> CloneFactory.copy((RoleHierarchyVO.Parent) null, parent))
            .toList());
  }
}
