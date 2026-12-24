package com.municipal.rbaccore.api.role;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.municipal.rbaccore.api.role.dto.RoleConstraintDTO;
import com.municipal.rbaccore.api.role.vo.RoleConstraintVO;
import com.municipal.rbaccore.api.shared.ApiLimits;
import com.municipal.rbaccore.service.port.role.ConstraintMembershipGateway.Names;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.port.security.Managed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 授权规则维护的 HTTP 入口，写入由选定策略原子校验并保存。 */
@RestController
@RequestMapping("/api/role-constraints")
@Managed
@RequiredArgsConstructor
public class RoleConstraintController {
  private final RoleConstraintUseCase service;

  /** 返回分页规则及可用类型。 */
  @GetMapping
  public RoleConstraintVO list(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @RequestParam(defaultValue = "0")
      @Min(0)
      int page,
      @RequestParam(defaultValue = "20")
      @Min(1)
      @Max(100)
      int size,
      @RequestParam(defaultValue = "")
      @Size(max = 100)
      String keyword,
      @RequestParam(required = false)
      RoleConstraintUseCase.Relation relation,
      @RequestParam(required = false)
      @Pattern(regexp = "[A-Z][A-Z0-9_]{0,39}")
      String type) {
    RoleConstraintUseCase.Page result = service.list(header, page, size, keyword.strip(), relation, type);
    return new RoleConstraintVO(
        result.items().stream().map(item -> view(item, result.names())).toList(),
        result.types().stream().map(item -> CloneFactory.copy((RoleConstraintVO.Type) null, item)).toList(),
        result.total());
  }

  /** 新建规则时一并验证当前关系。 */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public RoleConstraintVO.Rule create(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @Valid
      @RequestBody
      RoleConstraintDTO dto) {
    return view(service.save(header, null, definition(dto)));
  }

  /** 对既有规则整体替换，冲突时原值继续有效。 */
  @PutMapping("/{id}")
  public RoleConstraintVO.Rule replace(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id,
      @Valid
      @RequestBody
      RoleConstraintDTO dto) {
    return view(service.save(header, id, definition(dto)));
  }

  /** 撤销规则并保留现有角色、权限和授予记录。 */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(
      @RequestHeader(value = "Authorization", required = false)
      String header,
      @PathVariable
      @Positive
      @Max(ApiLimits.MAX_ID)
      Long id) {
    service.remove(header, id);
  }

  /** 由实际处理器构造应用层输入。 */
  private RoleConstraintUseCase.Definition definition(RoleConstraintDTO dto) {
    return CloneFactory.copy((RoleConstraintUseCase.Definition) null, dto);
  }

  /** 保存后的回显和列表使用相同的说明。 */
  private RoleConstraintVO.Rule view(RoleConstraintUseCase.Saved saved) {
    return view(saved.item(), saved.names());
  }

  /** 内部定义和报文定义按同名字段复制，说明根据名称目录生成。 */
  private RoleConstraintVO.Rule view(RoleConstraintUseCase.Rule source, Names names) {
    ConstraintText text = new ConstraintText(source.definition(), names);
    return new RoleConstraintVO.Rule(
        source.id(), CloneFactory.copy((RoleConstraintVO.Definition) null, source.definition()),
        text.description(), text.memberLabels(), text.scopeLabels());
  }
}
