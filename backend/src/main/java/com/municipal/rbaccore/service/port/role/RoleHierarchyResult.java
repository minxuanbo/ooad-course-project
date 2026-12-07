package com.municipal.rbaccore.service.port.role;

import java.util.List;

/** 角色继承结构同时保留直接关系和可达的祖先定义。 */
public record RoleHierarchyResult(Long roleId, List<Parent> parents, List<Parent> ancestors) {
  /** 目录包含启停状态，便于管理者看见未参与运行授权的配置。 */
  public record Parent(Long id, String code, String name, Boolean enabled) {}
}
