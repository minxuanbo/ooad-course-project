package com.municipal.rbaccore.r35;

import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.excel.SourceCellsJson;
import com.municipal.rbaccore.infrastructure.excel.WorkbookImportPlanner;
import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.fullpower.FullPowerJpaInitializationRepositoryAdapter;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.functional.bootstrap.FunctionalInitialAuthorizationService;
import com.municipal.rbaccore.service.functional.security.FunctionalMaintenanceGuard;
import com.municipal.rbaccore.service.port.bootstrap.AuthorizationBootstrapUseCase;
import com.municipal.rbaccore.service.port.importing.ImportPlan;
import com.municipal.rbaccore.service.structured.bootstrap.RoleBootstrapPlanner;
import com.municipal.rbaccore.service.structured.bootstrap.StructuredInitialAuthorizationService;
import com.municipal.rbaccore.service.structured.security.StructuredMaintenanceGuard;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.test.util.ReflectionTestUtils;

/** 原件值与实体快照一一对应，替身只用于控制仓储读边界的不一致结果。 */
final class InitializationFixture {
  static final ImportPlan SOURCE = new WorkbookImportPlanner().read(TestProjectPaths.sources());
  final BootstrapReceiptJpaRepository receipts = mock(BootstrapReceiptJpaRepository.class);
  final ImportSourceJpaRepository sources = mock(ImportSourceJpaRepository.class);
  final DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
  final UserJpaRepository users = mock(UserJpaRepository.class);
  final RoleJpaRepository roles = mock(RoleJpaRepository.class);
  final ApplicationSystemJpaRepository systems = mock(ApplicationSystemJpaRepository.class);
  final PermissionJpaRepository permissions = mock(PermissionJpaRepository.class);
  final ApiResourceJpaRepository apis = mock(ApiResourceJpaRepository.class);
  private final FunctionalMaintenanceGuard functionalGuard = mock(FunctionalMaintenanceGuard.class);
  private final StructuredMaintenanceGuard structuredGuard = mock(StructuredMaintenanceGuard.class);
  final Map<String, DepartmentEntity> organization = new LinkedHashMap<>();
  final List<UserEntity> accounts = new ArrayList<>();
  final List<ImportSourceEntity> records = new ArrayList<>();
  final DepartmentEntity root;
  final UserEntity administrator;
  final ImportSourceEntity adminSource;

  /** 用真实原件建立可比对数据，避免靠宽松的mock默认值掩盖前置失败。 */
  InitializationFixture() throws Exception {
    ObjectMapper mapper = new ObjectMapper();
    long id = 0;
    for (ImportPlan.Organization row : SOURCE.organizations()) {
      if (!organization.containsKey(row.targetName())) {
        DepartmentEntity department = new DepartmentEntity(row.targetCode(), row.targetName());
        ReflectionTestUtils.setField(department, "id", ++id);
        organization.put(row.targetName(), department);
      }
    }
    for (ImportPlan.Organization row : SOURCE.organizations()) {
      if (row.name().trim().equals(row.targetName()) && !row.parent().isBlank())
        organization.get(row.targetName()).moveTo(organization.get(row.parent()));
      records.add(
          ImportSourceEntity.organization(
              row,
              SOURCE.organizationSha256(),
              mapper.writeValueAsString(List.of(row.name(), row.manager(), row.parent())),
              organization.get(row.targetName())));
    }
    root = organization.get("总公司");
    id = 0;
    for (ImportPlan.Employee row : SOURCE.employees()) {
      UserEntity user =
          new UserEntity(
              row.username(),
              "already-encoded",
              row.name(),
              organization.get(row.targetDepartment()),
              true);
      ReflectionTestUtils.setField(user, "id", ++id);
      accounts.add(user);
      records.add(
          ImportSourceEntity.employee(
              row,
              SOURCE.employeeSha256(),
              mapper.writeValueAsString(
                  List.of(
                      row.name(),
                      row.username(),
                      row.company(),
                      row.department(),
                      row.position(),
                      row.phone())),
              user));
    }
    administrator = new UserEntity("admin", "already-encoded", "维护账号", root, true);
    ReflectionTestUtils.setField(administrator, "id", ++id);
    accounts.add(administrator);
    adminSource = ImportSourceEntity.bootstrap(administrator);
    records.add(adminSource);
    when(sources.findAll()).thenReturn(records);
    when(sources.findAllByKind(ImportSourceEntity.Kind.BOOTSTRAP)).thenReturn(List.of(adminSource));
    when(sources.findByKindAndSourceKey(ImportSourceEntity.Kind.ORGANIZATION, "总公司"))
        .thenReturn(records.stream().filter(s -> s.getSourceKey().equals("总公司")).findFirst());
    when(users.countBinaryLoginColumns()).thenReturn(2L);
    when(users.findAllForBootstrap()).thenReturn(accounts);
    when(departments.subtreeIds(root.getId()))
        .thenReturn(organization.values().stream().map(DepartmentEntity::getId).toList());
    when(departments.countByDeletedFalse()).thenReturn((long) organization.size());
    when(roles.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(systems.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(permissions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(apis.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(departments.findAll()).thenReturn(List.copyOf(organization.values()));
  }

  /** 使用与两种直接访问 JPA 的策略一致的实体快照构造领域仓储。 */
  FullPowerJpaInitializationRepositoryAdapter fullPowerRepository() {
    return new FullPowerJpaInitializationRepositoryAdapter(
        new SourceCellsJson(new ObjectMapper()),
        departments,
        users,
        sources,
        systems,
        apis,
        permissions,
        roles,
        receipts);
  }

  /** 使用正常序列化器建立待测策略，保留快照中已设置的异常事实。 */
  AuthorizationBootstrapUseCase service(boolean functional) {
    return service(functional, new ObjectMapper());
  }

  /** 序列化失败时同样要经过策略自己的来源校验。 */
  AuthorizationBootstrapUseCase service(boolean functional, ObjectMapper mapper) {
    Clock clock = Clock.fixed(Instant.parse("2026-11-23T00:00:00Z"), ZoneOffset.UTC);
    if (functional) {
      return new FunctionalInitialAuthorizationService(
          new com.municipal.rbaccore.service.functional.bootstrap.RoleBootstrapPlanner(
              path -> SOURCE),
          receipts,
          sources,
          departments,
          users,
          roles,
          systems,
          permissions,
          apis,
          functionalGuard,
          clock,
          mapper);
    }
    return new StructuredInitialAuthorizationService(
        new RoleBootstrapPlanner(path -> SOURCE),
        receipts,
        sources,
        departments,
        users,
        roles,
        systems,
        permissions,
        apis,
        structuredGuard,
        clock,
        mapper);
  }

  /** 任何管理员复核错误都必须早于发布后的最后维护者检查。 */
  void verifyNoRetentionCheck() {
    verify(functionalGuard, never()).retainOne();
    verify(structuredGuard, never()).retainOne();
  }

  /** 不存在于来源的额外读取结果，用于验证计数相同但个体不同也会拒绝。 */
  UserEntity extra(String username) {
    UserEntity user = new UserEntity(username, "already-encoded", "额外读取", root, true);
    ReflectionTestUtils.setField(user, "id", 999999L);
    return user;
  }
}
