package com.municipal.rbaccore.service.fullpower.domain.model;

import java.util.Set;

/** 搜索约束包含当前页窗口，所有可扩张列表都在数据库计算总数。 */
public final class SearchCriteria {
  /** 应用管理目录按名称、编码及启停状态筛选。 */
  public record Systems(String q, Boolean enabled, int page, int size) {}

  private SearchCriteria() {}

  /** 按已核实的组织范围搜索人员。 */
  public record Users(
      OrganizationFacts.Scope scope, String q, Boolean enabled, Long roleId, int page, int size) {}

  /** 全组织角色目录按名称、编码、启停、类型及所属部门筛选。 */
  public record Roles(
      String q, Boolean enabled, int page, int size, Role.Type type, Long ownerDepartmentId,
      Long policyDepartmentId, Set<Long> policyAncestors, boolean policyAllowed) {}

  /** API目录按系统、方法及模板分页。 */
  public record Apis(ApplicationSystem system, String q, int page, int size) {}
}
