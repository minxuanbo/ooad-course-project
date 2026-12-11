package com.municipal.rbaccore.service.fullpower.domain.model;

import lombok.Getter;
import lombok.experimental.Accessors;

/** 部门实例拥有组织位置、名称和软删除状态，通过维护上下文核实跨节点条件。 */
@Getter
@Accessors(fluent = true)
public final class Department {
  private final Long id;
  private final String code;
  private String name;
  private final Long parentId;
  private final Type type;
  private boolean deleted;

  /** 组织层级与显示权限的取值只在本策略内部解释。 */
  public enum Type {
    HEADQUARTERS,
    COMPANY,
    DEPARTMENT,
    PROJECT
  }

  /** 部门数据库身份。 */
  public record Key(Long value) {}

  /** 从持久化事实恢复部门；应用写入必须使用实例行为。 */
  public Department(Long id, String code, String name, Long parentId, Type type, boolean deleted) {
    this.id = id;
    this.code = code;
    this.name = name;
    this.parentId = parentId;
    this.type = type;
    this.deleted = deleted;
  }

  /** 父节点决定是否可创建子节点，保留原编码及组织位置。 */
  public Department openChild(String code, String name, Type type, DepartmentMaintenance authority) {
    authority.requireChild(this, name, type);
    return new Department(null, code, name.trim(), id, type, false);
  }

  /** 改名成功才改变聚合，原名称在同级冲突或范围失败时保持。 */
  public Department renameTo(String name, DepartmentMaintenance authority) {
    authority.requireName(this, name);
    this.name = name.trim();
    return this;
  }

  /** 只有满足当前占用规则时才写入墓碑，身份和来源保持稳定。 */
  public Department retire(OrganizationFacts.Usage usage, DepartmentMaintenance authority) {
    authority.requireRemoval(this, usage);
    deleted = true;
    return this;
  }
}
