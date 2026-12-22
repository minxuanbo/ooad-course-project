package com.municipal.rbaccore.shared;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.excel.SourceCellsJson;
import com.municipal.rbaccore.infrastructure.persistence.entity.DepartmentEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.port.error.ImportException;
import com.municipal.rbaccore.service.port.importing.*;
import com.municipal.rbaccore.service.port.security.PasswordHashing;
import java.nio.file.Path;
import java.util.List;
import org.mockito.ArgumentCaptor;

/** 核对导入的非空库保护及组织顺序，数据库约束与回滚另由集成测试验证。 */
public abstract class ImportReadContractFixture {
  /** 两个工程各自提供服务构造器，只共用输入和结果断言。 */
  @FunctionalInterface
  protected interface ServiceFactory {
    /** 按本次场景的仓储和工作簿读取器创建待测服务。 */
    ImportUseCase create(
        SourceCellsJson cells, DepartmentJpaRepository departments,
        UserJpaRepository users, ImportSourceJpaRepository sources,
        SourceWorkbookReader reader, PasswordHashing hashing);
  }

  private static final Path DIRECTORY = Path.of("unused-import-port");
  private final BootstrapCredentials credentials =
      new BootstrapCredentials("employee", "administrator", "admin");
  private final ImportPlan.Organization root =
      new ImportPlan.Organization(2, "总公司", "负责人", "", "总公司", "root");
  private final ImportPlan.Organization child =
      new ImportPlan.Organization(3, "部门", "负责人", "总公司", "部门", "child");

  /** 组织非空而账号为空也不能被当作空库认领。 */
  protected void assertNonEmptyTargetRejected(ServiceFactory factory) {
    Fixture fixture = new Fixture(factory, List.of(root));
    when(fixture.departments.count()).thenReturn(1L);
    assertEquals("TARGET_NOT_EMPTY", assertThrows(ImportException.class,
        () -> fixture.service.importDirectory(DIRECTORY, credentials)).getCode());
    verify(fixture.departments, never()).save(any());
    Fixture existingAccount = new Fixture(factory, List.of(root));
    when(existingAccount.users.count()).thenReturn(1L);
    assertEquals("TARGET_NOT_EMPTY", assertThrows(ImportException.class,
        () -> existingAccount.service.importDirectory(DIRECTORY, credentials)).getCode());
    verify(existingAccount.departments, never()).count();
  }

  /** 端口提供乱序计划仍按依赖保存；不可解析的父链明确停止。 */
  protected void assertOrganizationOrder(ServiceFactory factory) {
    Fixture fixture = new Fixture(factory, List.of(child, root));
    fixture.service.importDirectory(DIRECTORY, credentials);
    ArgumentCaptor<DepartmentEntity> saved = ArgumentCaptor.forClass(DepartmentEntity.class);
    verify(fixture.departments, times(2)).save(saved.capture());
    assertEquals(List.of("root", "child"),
        saved.getAllValues().stream().map(DepartmentEntity::getCode).toList());
    assertSame(saved.getAllValues().getFirst(), saved.getAllValues().get(1).getParent());
    Fixture unresolved = new Fixture(factory, List.of(child));
    assertEquals("ORGANIZATION_INVALID", assertThrows(ImportException.class,
        () -> unresolved.service.importDirectory(DIRECTORY, credentials)).getCode());
    verify(unresolved.sources, never()).saveAllAndFlush(any());
  }

  /** 替身只提供已校验计划和存储回传值，不宣称验证数据库。 */
  private static final class Fixture {
    private final DepartmentJpaRepository departments = mock(DepartmentJpaRepository.class);
    private final UserJpaRepository users = mock(UserJpaRepository.class);
    private final ImportSourceJpaRepository sources = mock(ImportSourceJpaRepository.class);
    private final ImportUseCase service;

    /** 可控计划用于重排与缺父边界，生产原件解析另外实测。 */
    private Fixture(ServiceFactory factory, List<ImportPlan.Organization> organizations) {
      SourceWorkbookReader reader = path -> new ImportPlan(organizations, List.of(), "org", "people");
      when(users.countBinaryLoginColumns()).thenReturn(2L);
      when(users.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
      when(departments.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
      PasswordHashing hashing = mock(PasswordHashing.class);
      when(hashing.encode(any())).thenReturn("already-encoded");
      SourceCellsJson cells = new SourceCellsJson(new ObjectMapper());
      service = factory.create(cells, departments, users, sources, reader, hashing);
    }
  }
}
