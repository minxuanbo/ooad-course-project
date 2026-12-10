package com.municipal.rbaccore.service.structured.constraint;

import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Type;
import java.util.Set;

/** 一个可注册的结构化规则处理器，包括其输入参数与判定。 */
public interface StructuredConstraintType {
  /** 类型编码及表单描述。 */
  Type type();

  /** 校验该类型接受的规则参数。 */
  boolean accepts(Definition rule);

  /** 判断单一主体的完整配置是否满足规则。 */
  boolean permits(Definition rule, Set<Long> memberIds);
}
