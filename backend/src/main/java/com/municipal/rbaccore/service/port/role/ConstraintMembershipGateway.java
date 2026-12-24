package com.municipal.rbaccore.service.port.role;

import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 授权约束所需的事务内直接配置投影，组合及判定由使用方完成。 */
public interface ConstraintMembershipGateway {
  /** 批量读取规则页展示所需的名称，避免每个成员分别回查。 */
  Names names(List<Definition> rules);

  /** 冲突发生时补齐来源角色及需要提示的授权主体。 */
  Names conflictNames(Definition rule, Long subject, Set<Long> sources);

  /** 两类编号空间相互独立，人员姓名仅用于已授权的人员操作。 */
  record Names(Map<Long, String> roles, Map<Long, String> permissions, String employee) {}

  /** 在写锁内检查适用对象存在，旧表单不得覆盖已有的限定范围。 */
  void requireScopeTargets(Definition rule, String previousScope);

  /** 当前任职部门，包含停用账号。 */
  Map<Long, Long> userDepartments();

  /** 未删除部门的直接父节点，根部门对应 0。 */
  Map<Long, Long> departmentParents();

  /** 员工编号到直接授予角色编号的映射。 */
  Map<Long, Set<Long>> userRoles();

  /** 角色编号到直接配置权限编号的映射。 */
  Map<Long, Set<Long>> rolePermissions();

  /** 角色编号到直接父角色编号的映射。 */
  Map<Long, Set<Long>> roleParents();
}
