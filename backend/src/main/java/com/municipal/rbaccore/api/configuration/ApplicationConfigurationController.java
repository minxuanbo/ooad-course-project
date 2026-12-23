package com.municipal.rbaccore.api.configuration;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.configuration.dto.*;
import com.municipal.rbaccore.api.configuration.vo.*;
import com.municipal.rbaccore.api.resource.vo.SystemVO;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.service.port.configuration.*;
import com.municipal.rbaccore.service.port.security.Managed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 应用配置的 HTTP 适配。各业务实现负责关联一致性与锁后复核。 */
@RestController
@RequestMapping("/api/systems/{id}/configuration")
@Managed
@RequiredArgsConstructor
public class ApplicationConfigurationController {
  private final ApplicationConfigurationUseCase service;

  /** 打开应用配置页时读取当前完整配置与并发标记。 */
  @GetMapping
  public ApplicationConfigurationSnapshotVO get(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id) {
    return view(service.snapshot(header, id));
  }

  /** 上传规范只产生预览，不保存API或角色。 */
  @PostMapping("/import")
  public ApplicationConfigurationImportVO preview(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id,
      @RequestBody
      @Valid
      ApplicationConfigurationImportDTO dto) {
    return new ApplicationConfigurationImportVO(
        service.preview(header, id, dto.document()).stream()
            .map(value -> CloneFactory.copy((ApplicationConfigurationPlanVO.ApiVO) null, value))
            .toList());
  }

  /** 保存当前应用配置，启停在应用管理中单独维护。 */
  @PostMapping("/save")
  public ApplicationConfigurationSnapshotVO save(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id,
      @RequestBody
      @Valid
      SaveApplicationConfigurationDTO dto) {
    return view(service.save(header, id, command(dto.plan())));
  }

  /** 嵌套集合元素类型不同，明确转换后组成共享命令。 */
  private ApplicationConfigurationPlan command(ApplicationConfigurationPlanDTO dto) {
    return new ApplicationConfigurationPlan(
        dto.baseFingerprint(),
        dto.entryUrl(),
        dto.loginPermissionCode(),
        dto.apis().stream()
            .map(value -> CloneFactory.copy((ApplicationConfigurationPlan.Api) null, value))
            .toList(),
        dto.permissions().stream()
            .map(value -> CloneFactory.copy((ApplicationConfigurationPlan.Permission) null, value))
            .toList(),
        dto.roleGrants().stream()
            .map(value -> CloneFactory.copy((ApplicationConfigurationPlan.Grant) null, value))
            .toList());
  }

  /** 集合元素映射使用真实0.0.2构造器映射，外层不同类型显式组装。 */
  private ApplicationConfigurationSnapshotVO view(ApplicationConfigurationSnapshot snapshot) {
    ApplicationConfigurationPlan source = snapshot.plan();
    ApplicationConfigurationPlanVO plan =
        new ApplicationConfigurationPlanVO(
            source.baseFingerprint(),
            source.entryUrl(),
            source.loginPermissionCode(),
            source.apis().stream()
                .map(value -> CloneFactory.copy((ApplicationConfigurationPlanVO.ApiVO) null, value))
                .toList(),
            source.permissions().stream()
                .map(value -> CloneFactory.copy((ApplicationConfigurationPlanVO.PermissionVO) null, value))
                .toList(),
            source.roleGrants().stream()
                .map(value -> CloneFactory.copy((ApplicationConfigurationPlanVO.GrantVO) null, value))
                .toList());
    return new ApplicationConfigurationSnapshotVO(
        CloneFactory.copy(new SystemVO(), snapshot.system()),
        plan,
        snapshot.roles().stream()
            .map(value -> CloneFactory.copy((ApplicationConfigurationSnapshotVO.RoleVO) null, value))
            .toList());
  }
}
