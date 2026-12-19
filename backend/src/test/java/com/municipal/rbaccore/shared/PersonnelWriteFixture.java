package com.municipal.rbaccore.shared;

import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.ddd.*;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ImportSourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.fullpower.*;
import com.municipal.rbaccore.service.ddd.application.support.*;
import com.municipal.rbaccore.service.ddd.application.user.DddUserManagementService;
import com.municipal.rbaccore.service.fullpower.application.support.*;
import com.municipal.rbaccore.service.fullpower.application.user.FullPowerUserManagementService;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.security.ManagementAccessUseCase;
import com.municipal.rbaccore.service.port.user.UserManagementUseCase;
import com.municipal.rbaccore.service.structured.user.StructuredUserManagementService;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 四策略读取同一组组织记录，分别执行真实范围策略和领域映射。 */
public abstract class PersonnelWriteFixture extends FunctionalOrganizationFixture {
  protected final Fixture structured = new Fixture();
  protected final JpaOrganizationRepositoryAdapter dddDepartments =
      new JpaOrganizationRepositoryAdapter(departments, users, roles, sources);
  protected final FullPowerJpaOrganizationRepositoryAdapter fullDepartments =
      new FullPowerJpaOrganizationRepositoryAdapter(departments, users, roles, sources);
  protected final JpaUserRepositoryAdapter dddUsers =
      new JpaUserRepositoryAdapter(users, roles, departments, sources);
  protected final FullPowerJpaUserRepositoryAdapter fullUsers =
      new FullPowerJpaUserRepositoryAdapter(users, roles, departments, sources);
  protected final DddScope dddScope = new DddScope(dddDepartments);
  protected final FullPowerScope fullScope = new FullPowerScope(fullDepartments);
  protected final DddRequestAccess dddRequests = new DddRequestAccess(auth, permissions, requests);
  protected final FullPowerRequestAccess fullRequests =
      new FullPowerRequestAccess(auth, permissions, requests);
  protected final DddWrite dddWrite =
      new DddWrite(guard, dddRequests, mock(ManagementAccessUseCase.class));
  protected final FullPowerWrite fullWrite =
      new FullPowerWrite(guard, fullRequests, mock(ManagementAccessUseCase.class));

  /** 范围预读返回有效目标，单条查询可单独模拟其后发现的删除状态。 */
  protected PersonnelWriteFixture() {
    when(departments.findAll()).thenReturn(List.of(root, child));
    when(sources.findSourceDepartmentId(ImportSourceEntity.Kind.ORGANIZATION, "总公司"))
        .thenReturn(Optional.of(1L));
  }

  /** 设置目标节点单条查询的墓碑状态，预读目录保持有效。 */
  protected void retireTarget() {
    DepartmentEntity retired = department(2L, root, DepartmentType.DEPARTMENT);
    retired.setDeleted(true);
    when(departments.findById(2L)).thenReturn(Optional.of(retired));
  }

  /** 独立实例共用技术输入，比较各策略异常与写后人员结果。 */
  protected List<UserManagementUseCase> personnelServices() {
    return List.of(
        personnel,
        new StructuredUserManagementService(
            () -> Set.of("rbac"),
            structured.auth,
            requests,
            structured.permissions,
            structured.scope,
            structured.guard,
            users,
            structured.authority,
            roles,
            departments,
            encoder),
        new DddUserManagementService(
            () -> Set.of("rbac"),
            auth,
            dddUsers,
            mock(com.municipal.rbaccore.service.ddd.domain.repository.RoleRepository.class),
            dddDepartments,
            mock(
                com.municipal.rbaccore.service.ddd.domain.repository.AuthorizationRepository.class),
            dddScope,
            dddRequests,
            dddWrite,
            encoder),
        fullPersonnel());
  }

  /** 调动需要完整的当前人员、角色与组织事实。 */
  protected FullPowerUserManagementService fullPersonnel() {
    return new FullPowerUserManagementService(
        () -> Set.of("rbac"),
        auth,
        fullUsers,
        mock(com.municipal.rbaccore.service.fullpower.domain.repository.RoleRepository.class),
        fullDepartments,
        new FullPowerJpaAuthorizationRepositoryAdapter(users, roles, departments),
        new FullPowerJpaAssignableRoleQueryGateway(roles),
        fullScope,
        fullRequests,
        fullWrite,
        encoder);
  }
}
