package com.municipal.rbaccore.api.role.vo;

import cn.edu.xmu.clonefactory.CopyFrom;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import java.util.List;

/** 授权约束管理页响应，包括当前策略提供的类型选项。 */
public record RoleConstraintVO(List<Rule> items, List<Type> types, long total) {
  /** 规则配置及其持久化编号。 */
  public record Rule(Long id, Definition definition) {}

  /** 可保存与回读的规则参数。 */
  @CopyFrom(RoleConstraintUseCase.Definition.class)
  public record Definition(
      String name,
      RoleConstraintUseCase.Relation relation,
      String type,
      List<Long> memberIds,
      List<Long> requiredIds,
      Integer minimum,
      Integer maximum) {}

  /** 告知界面当前类型允许哪些附加输入。 */
  @CopyFrom(RoleConstraintUseCase.Type.class)
  public record Type(String code, String name, boolean bounds, boolean prerequisites) {}
}
