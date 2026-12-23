package com.municipal.rbaccore.service.fullpower.domain.repository;

import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.fullpower.domain.model.SearchCriteria;
import com.municipal.rbaccore.service.fullpower.domain.model.User;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 人员聚合仓储，登录匹配保留候选而非返回已经判断的身份。 */
public interface UserRepository {
  /** 读取人员完整角色，用于管理保护和角色替换。 */
  Optional<User> find(User.Key key);

  /** 同时按工号和手机号返回实际命中的账号。 */
  List<User> match(User.LoginIdentity identity);

  /** 批量返回已被现有账号占用的工号或手机号，不向领域暴露其他账号资料。 */
  Set<User.LoginIdentity> occupied(Set<User.LoginIdentity> identifiers);

  /** 写入一组已核对的新员工，所有实体使用与单建相同的持久化保护。 */
  void createAll(List<User> employees);

  /** 保存变更后的人员状态和直接角色集合。 */
  User save(User user);

  /** 持久化新人员，标识唯一性由调用方业务事务先行校验。 */
  User create(User user);

  /** 按范围及筛选分页读取账号和当前角色摘要。 */
  DomainPage<User> search(SearchCriteria.Users criteria);

  /** 聚合范围内全部账号、启用账号以及每个直属部门的人数。 */
  OrganizationFacts.Statistics statistics(OrganizationFacts.Scope scope);

  /** 仅写回已验证人员的密码哈希，不重建关联。 */
  void savePassword(User user);

  /** 在当前事务中只写入资料字段，保留授权和口令。 */
  void saveProfile(User user);
}
