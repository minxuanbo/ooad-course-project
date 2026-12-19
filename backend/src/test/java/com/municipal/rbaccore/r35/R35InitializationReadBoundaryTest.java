package com.municipal.rbaccore.r35;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.service.port.error.BusinessException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** R35仓储读边界的单元测试：模拟相互矛盾的快照，真实SQL约束和回滚由MySQL契约验证。 */
class R35InitializationReadBoundaryTest {
  private static final Path DIRECTORY = Path.of("unused-source-port");

  /** 任一目录仓储报告已有定义就不能认领，不能依赖其他计数恰好相符。 */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("TC-R35 任一授权目录报告非空均拒绝无回执的首次认领")
  void R35_EachCatalogRejectsUnreceiptedData(boolean functional) throws Exception {
    List<Consumer<InitializationFixture>> cases = List.of(f -> when(f.roles.count()).thenReturn(1L),
        f -> when(f.systems.count()).thenReturn(1L), f -> when(f.permissions.count()).thenReturn(1L),
        f -> when(f.apis.count()).thenReturn(1L));
    for (Consumer<InitializationFixture> change : cases) {
      InitializationFixture fixture = new InitializationFixture();
      change.accept(fixture);
      assertConflict(() -> fixture.service(functional).preview(DIRECTORY));
      verify(fixture.receipts, never()).saveAndFlush(any());
    }
  }

  /** 来源读取不一致必须失败关闭；下层异常不能变成初次授权成功。 */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("TC-R35 来源快照缺损、目标错误、根不完整和管理员绑定错误全部拒绝")
  void R35_RejectsInconsistentSourceReads(boolean functional) throws Exception {
    List<Consumer<InitializationFixture>> cases = List.of(
        f -> when(f.sources.findAll()).thenReturn(f.records.subList(1, f.records.size())),
        f -> when(f.users.countBinaryLoginColumns()).thenReturn(1L),
        f -> ReflectionTestUtils.setField(f.records.getFirst(), "sourceKey", "missing-source-key"),
        f -> ReflectionTestUtils.setField(f.records.getFirst(), "fileSha256", "different"),
        f -> ReflectionTestUtils.setField(f.records.getFirst(), "sourceRow", 999),
        f -> ReflectionTestUtils.setField(f.records.getFirst(), "sourceJson", "[]"),
        f -> ReflectionTestUtils.setField(f.records.getFirst(), "department", f.organization.values().stream().filter(d -> d != f.root).findFirst().orElseThrow()),
        f -> when(f.sources.findByKindAndSourceKey(ImportSourceEntity.Kind.ORGANIZATION, "总公司")).thenReturn(Optional.empty()),
        f -> when(f.departments.subtreeIds(f.root.getId())).thenReturn(List.of(f.root.getId())),
        f -> ReflectionTestUtils.setField(f.root, "parent", new DepartmentEntity("foreign", "另一个根")),
        f -> when(f.sources.findAllByKind(ImportSourceEntity.Kind.BOOTSTRAP)).thenReturn(List.of()),
        f -> ReflectionTestUtils.setField(f.adminSource, "sourceKey", "different-admin"));
    for (Consumer<InitializationFixture> change : cases) {
      InitializationFixture fixture = new InitializationFixture();
      change.accept(fixture);
      assertConflict(() -> fixture.service(functional).preview(DIRECTORY));
      verify(fixture.receipts, never()).saveAndFlush(any());
    }
    InitializationFixture serializer = new InitializationFixture();
    ObjectMapper broken = mock(ObjectMapper.class);
    when(broken.writeValueAsString(any())).thenThrow(new JsonProcessingException("serialization failure") {});
    assertEquals("来源内容无法核对", assertThrows(BusinessException.class,
        () -> serializer.service(functional, broken).preview(DIRECTORY)).getMessage());
  }

  /** 同一来源和账号查询返回不同集合时，不因总数正确就忽略个体归属。 */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("TC-R35 账号总数、个体缺失、既有角色和部门漂移分别拒绝")
  void R35_ChecksIndividualAccountsBeyondTotals(boolean functional) throws Exception {
    List<Consumer<InitializationFixture>> cases = List.of(
        f -> when(f.users.findAllForBootstrap()).thenReturn(f.accounts.subList(1, f.accounts.size())),
        f -> { List<UserEntity> changed = new ArrayList<>(f.accounts); changed.set(0, f.extra("unmapped")); when(f.users.findAllForBootstrap()).thenReturn(changed); },
        f -> f.accounts.getFirst().moveTo(f.organization.values().stream().filter(d -> d != f.accounts.getFirst().getDepartment()).findFirst().orElseThrow()),
        f -> f.accounts.getFirst().assignRole(new RoleEntity("prior-role", "原角色")));
    for (Consumer<InitializationFixture> change : cases) {
      InitializationFixture fixture = new InitializationFixture();
      change.accept(fixture);
      assertConflict(() -> fixture.service(functional).preview(DIRECTORY));
    }
  }

  /** 最后一步再次核验管理员，只有完全相同的来源身份和根归属才可写完成标记。 */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("TC-R35 发布前管理员账号缺失、身份改变或非根归属均不写完成回执")
  void R35_RechecksAdministratorBeforeCompletionReceipt(boolean functional) throws Exception {
    for (int scenario = 0; scenario < 3; scenario++) {
      InitializationFixture fixture = new InitializationFixture();
      List<UserEntity> changed = new ArrayList<>(fixture.accounts);
      UserEntity alternative = fixture.extra(scenario == 0 ? "different" : "admin");
      if (scenario == 2) {
        ReflectionTestUtils.setField(alternative, "id", fixture.administrator.getId());
        alternative.moveTo(fixture.organization.values().stream().filter(d -> d != fixture.root).findFirst().orElseThrow());
      }
      changed.set(changed.size() - 1, alternative);
      when(fixture.users.findAllForBootstrap()).thenReturn(changed);
      assertConflict(() -> fixture.service(functional).initialize(DIRECTORY));
      verify(fixture.receipts, never()).saveAndFlush(any());
      fixture.verifyNoRetentionCheck();
    }
  }

  /** 原件或规则摘要不符时已有回执不能被当成幂等成功。 */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("TC-R35 已有完成回执摘要不一致时拒绝再次发布")
  void R35_ReceiptHashMismatchRejectsPublish(boolean functional) throws Exception {
    InitializationFixture fixture = new InitializationFixture();
    when(fixture.receipts.findById("rbac-initial-roles")).thenReturn(Optional.of(
        new BootstrapReceiptEntity("different", Instant.parse("2026-11-23T00:00:00Z"))));
    assertConflict(() -> fixture.service(functional).initialize(DIRECTORY));
    verify(fixture.receipts, never()).saveAndFlush(any());
  }

  /** 来源数相同也不能用另一条记录顶替缺失键，已有回执的预览只核对来源。 */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @DisplayName("TC-R35 来源键缺失明确拒绝，已有回执预览不重复认领目录")
  void R35_MissingKeyAndReceiptedPreview(boolean functional) throws Exception {
    InitializationFixture missing = new InitializationFixture();
    List<ImportSourceEntity> changed = new ArrayList<>(missing.records);
    changed.set(0, ImportSourceEntity.bootstrap(missing.extra("unmapped-source")));
    when(missing.sources.findAll()).thenReturn(changed);
    assertConflict(() -> missing.service(functional).preview(DIRECTORY));
    InitializationFixture receipted = new InitializationFixture();
    when(receipted.receipts.existsById("rbac-initial-roles")).thenReturn(true);
    assertEquals(10000, receipted.service(functional).preview(DIRECTORY).assignments().size());
    verify(receipted.roles, never()).count();
  }

  /** 仅检查稳定离线冲突码；数据库事务正确性不由本单元替身宣称。 */
  private void assertConflict(org.junit.jupiter.api.function.Executable action) {
    BusinessException failure = assertThrows(BusinessException.class, action);
    assertEquals(409, failure.getStatus());
    assertEquals("BOOTSTRAP_CONFLICT", failure.getCode());
  }
}
