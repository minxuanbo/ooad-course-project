package com.municipal.rbaccore.service.port.role;

import java.util.List;

/** 四套实现共用的授权约束管理契约。 */
public interface RoleConstraintUseCase {
  /** 在报文解析前拒绝缺少实际操作权限或全局维护资格的请求。 */
  void checkAccess(String header);

  /** 读取分页规则及当前策略注册的规则类型。 */
  Page list(String header, int page, int size, String keyword, Relation relation, String type);

  /** 保存规则，现有配置须满足变更后的约束。 */
  Saved save(String header, Long id, Definition definition);

  /** 移除规则，不改动人员或角色已经配置的授权关系。 */
  void remove(String header, Long id);

  /** 约束的主体与成员方向。 */
  enum Relation {
    USER_ROLE,
    ROLE_PERMISSION
  }

  /** 适用主体独立于规则成员，部门范围按当前组织树包含下级。 */
  enum Scope {
    ALL,
    INCLUDE,
    EXCLUDE,
    DEPARTMENT
  }

  /** 规则定义中的稳定 ID 与可选参数。 */
  record Definition(
      String name,
      Relation relation,
      String type,
      List<Long> memberIds,
      List<Long> requiredIds,
      Integer minimum,
      Integer maximum,
      Scope scope,
      List<Long> scopeIds) {
    /** 旧的内部调用未限定主体，继续按全局规则处理。 */
    public Definition(
        String name, Relation relation, String type, List<Long> memberIds,
        List<Long> requiredIds, Integer minimum, Integer maximum) {
      this(name, relation, type, memberIds, requiredIds, minimum, maximum, Scope.ALL, List.of());
    }

    /** 未指定时新规则覆盖全部主体，更新旧规则时另核对是否明确提交。 */
    public Scope scope() {
      return scope == null ? Scope.ALL : scope;
    }

    /** 用于避免旧版表单在不知情时把限定范围改为全局。 */
    public boolean scopeSpecified() {
      return scope != null;
    }

    /** 保留 API 校验后的顺序和完整列表。 */
    public Definition {
      scopeIds = scopeIds == null ? List.of() : List.copyOf(scopeIds);
      memberIds = List.copyOf(memberIds);
      requiredIds = requiredIds == null ? List.of() : List.copyOf(requiredIds);
    }
  }

  /** 带数据库编号的已保存规则。 */
  record Rule(Long id, Definition definition) {}

  /** 新建或更新后仍按同一份授权目录解释成员。 */
  record Saved(Rule item, ConstraintMembershipGateway.Names names) {}

  /** 描述规则表单所需字段，类型本身由策略注册。 */
  record Type(String code, String name, boolean bounds, boolean prerequisites) {}

  /** 规则分页与无需逐行查询的类型选项。 */
  record Page(List<Rule> items, List<Type> types, long total, ConstraintMembershipGateway.Names names) {}
}
