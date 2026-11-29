package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.model.policy.*;
import java.util.Set;

/** 授权策略边界测试共用的应用、部门及权限事实。 */
public abstract class AuthorizationFactsFixture {
  protected final ApplicationSystem rbac = new ApplicationSystem(1L, "rbac", "权限系统", true);
  protected final ApplicationSystem other = new ApplicationSystem(2L, "other", "其他系统", true);
  protected final Department root = new Department(1L, "root", "总公司", null, Department.Type.HEADQUARTERS, false);

  /** 只配置当前用例关心的权限集合，其他身份字段不参与断言。 */
  protected AuthorizationFacts facts(boolean enabled, Department department, Set<Permission> permissions) {
    Role administrator = new Role(1L, "administrator", "管理员", 5, true, permissions);
    return new AuthorizationFacts(new User(1L, "admin", "unused-hash", "示例", null, null,
        department, enabled, Set.of(administrator)));
  }

  /** API类型需要明确映射，单位策略测试可直接提供边界事实。 */
  protected Permission permission(Long id, ApplicationSystem system, Set<ApiResource> apis) {
    return new Permission(id, system, null, "p" + id, "权限", Permission.Type.API, true, apis);
  }

  /** 构造树位置的最小菜单节点，避免把API映射混入父链测试。 */
  protected Permission menu(Long id, ApplicationSystem system, Long parent) {
    return new Permission(id, system, parent, "menu" + id, "菜单", Permission.Type.MENU, true, Set.of());
  }
}
