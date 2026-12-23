package com.municipal.rbaccore.service.fullpower.domain.repository;

import com.municipal.rbaccore.service.fullpower.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.fullpower.domain.model.DomainPage;
import com.municipal.rbaccore.service.fullpower.domain.model.SearchCriteria;
import java.util.Optional;

/** 登记应用及其生命周期持久化，不承担实际授权决策。 */
public interface ApplicationSystemRepository {
  /** 领域条件分页读取应用，不向应用层泄露JPA技术类型。 */
  DomainPage<ApplicationSystem> search(SearchCriteria.Systems criteria);

  /** 保存同一应用事实，新增时领域编号为空，唯一冲突由适配器翻译。 */
  ApplicationSystem save(ApplicationSystem system);

  /** 返回显式目录中的领域系统事实，不在持久化层决定授权。 */
  java.util.List<ApplicationSystem> catalog();

  /** 根据本系统编码定位唯一目录。 */
  Optional<ApplicationSystem> findRbac();

  /** 读取应用登记的权限、资源及引用事实。 */
  ApplicationSystem.Registration registration(ApplicationSystem system);

  /** 清除已核准的登记及附属登录资格、入口资料。 */
  void delete(ApplicationSystem system);
}
