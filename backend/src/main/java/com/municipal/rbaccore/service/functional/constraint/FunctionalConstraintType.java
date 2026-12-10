package com.municipal.rbaccore.service.functional.constraint;

import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Type;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;

/** 为 Spring 注册纯规则函数的适配器，规则本身和输入不进入代理。 */
@RequiredArgsConstructor
public class FunctionalConstraintType {
  private final Type type;
  private final Predicate<Definition> shape;
  private final BiPredicate<Definition, Set<Long>> decision;

  /** 稳定的规则描述供 API 读取并标识扩展。 */
  public Type type() {
    return type;
  }

  /** 校验时直接调用独立的参数函数。 */
  public boolean accepts(Definition definition) {
    return shape.test(definition);
  }

  /** 将纯规则函数一次交给配置闭包计算。 */
  public BiPredicate<Definition, Set<Long>> decision() {
    return decision;
  }
}
