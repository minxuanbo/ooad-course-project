package com.municipal.rbaccore.r36;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.fullpower.application.bootstrap.FullPowerInitialAuthorizationService;
import com.municipal.rbaccore.service.fullpower.application.support.FullPowerImportManifest;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.InitialAuthorizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.InitializationRepository;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.error.ImportException;
import com.municipal.rbaccore.service.port.importing.SourceWorkbookReader;
import com.municipal.rbaccore.service.port.security.MaintenanceProtection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** 用原件和实体快照核验 FullPower 首次授权的发布条件及重复执行语义。 */
class R36FullPowerInitializationTest {
  private static final ImportManifest INPUT =
      FullPowerImportManifest.from(InitializationFixture.SOURCE);
  private static final BootstrapPlan PLAN =
      InitialAuthorizationPolicy.plan(
          INPUT,
          List.of(),
          Map.of(
              1,
              "employee",
              2,
              "project_manager",
              3,
              "department_manager",
              4,
              "company_leader",
              5,
              "system_admin"));
  private static final BootstrapPlan.Catalog EMPTY = new BootstrapPlan.Catalog(true, null);
  private static InitializationState state;

  /** 各用例共用只读快照，只在各场景局部复制有变化的事实。 */
  @BeforeAll
  static void loadSnapshot() throws Exception {
    state = new InitializationFixture().fullPowerRepository().inspect();
  }

  /** 以完整计划为对照，分别改变来源行数、员工分配数和目录回执。 */
  @Test
  @DisplayName("TC-R36 FullPower 发布要求完整来源与空目录，匹配回执保留后续调整")
  void R36_RequiresFullPlanAndMatchingReceipt() {
    assertEquals(10001, InitialAuthorizationPolicy.validate(PLAN, state, EMPTY).size());
    ImportManifest incomplete = new ImportManifest(List.of(), INPUT.people(), "org", "people");
    reject(new BootstrapPlan(incomplete, PLAN.employees(), PLAN.manifestHash()), state, EMPTY);
    reject(new BootstrapPlan(INPUT, List.of(), PLAN.manifestHash()), state, EMPTY);
    reject(PLAN, state, new BootstrapPlan.Catalog(false, "different"));
    reject(PLAN, state, new BootstrapPlan.Catalog(false, null));

    List<Department> nodes = new ArrayList<>(state.departments());
    nodes.add(new Department(99999L, "old", "已删除", null, Department.Type.DEPARTMENT, true));
    BootstrapPlan.Catalog receipt = new BootstrapPlan.Catalog(false, PLAN.manifestHash());
    assertTrue(
        InitialAuthorizationPolicy.validate(
                PLAN,
                new InitializationState(true, nodes, state.accounts(), state.sources()),
                receipt)
            .isEmpty());
    nodes.add(new Department(99998L, "other", "其他根", null, Department.Type.COMPANY, false));
    reject(PLAN, new InitializationState(true, nodes, state.accounts(), state.sources()), receipt);
  }

  /** 同名、同数不能代替逐项核对员工归属与管理员身份。 */
  @Test
  @DisplayName("TC-R36 FullPower 管理员错绑、非根归属、原有授权及员工计划漂移均拒绝")
  void R36_RejectsAccountAndAssignmentDrift() {
    InitializationState.Account admin = InitialAuthorizationPolicy.administrator(state);
    InitializationState.Account employee = state.accounts().getFirst();
    Long child =
        state.departments().stream()
            .filter(d -> d.parentId() != null)
            .findFirst()
            .orElseThrow()
            .id();
    rejectAccountChange(admin, "renamed", admin.departmentId(), admin.departmentCode(), 0);
    rejectAccountChange(admin, admin.username(), child, "child", 0);
    rejectAccountChange(admin, admin.username(), admin.departmentId(), admin.departmentCode(), 1);
    rejectAccountChange(
        employee, employee.username(), employee.departmentId(), employee.departmentCode(), 1);
    rejectAccountChange(employee, employee.username(), employee.departmentId(), "different", 0);

    List<InitializationState.Account> extra = new ArrayList<>(state.accounts());
    extra.add(new InitializationState.Account(99999L, "unknown", null, child, "child", 0));
    reject(PLAN, new InitializationState(true, state.departments(), extra, state.sources()), EMPTY);
    List<BootstrapPlan.Assignment> forged = new ArrayList<>(PLAN.employees());
    forged.set(0, new BootstrapPlan.Assignment("missing", 2, Role.ADMIN_LEVEL));
    reject(new BootstrapPlan(INPUT, forged, PLAN.manifestHash()), state, EMPTY);
  }

  /** 摘要提供者不可用时不生成计划，读取故障只向离线命令报告统一冲突。 */
  @Test
  @DisplayName("TC-R36 FullPower 摘要或来源读取失败中止发布")
  void R36_RejectsUnavailableDigestAndSources() {
    NoSuchAlgorithmException unavailable = new NoSuchAlgorithmException("unavailable");
    try (MockedStatic<MessageDigest> digest = mockStatic(MessageDigest.class)) {
      digest.when(() -> MessageDigest.getInstance("SHA-256")).thenThrow(unavailable);
      assertSame(
          unavailable,
          assertThrows(
                  IllegalStateException.class,
                  () -> InitialAuthorizationPolicy.plan(INPUT, List.of(), Map.of()))
              .getCause());
    }
    InitializationRepository repository = mock(InitializationRepository.class);
    when(repository.inspect())
        .thenThrow(new ImportException("IMPORT_DATABASE_ERROR", "private-sql"));
    FullPowerInitialAuthorizationService service =
        new FullPowerInitialAuthorizationService(
            mock(SourceWorkbookReader.class),
            repository,
            mock(MaintenanceProtection.class),
            Clock.systemUTC());
    BusinessException failure =
        assertThrows(BusinessException.class, service::initialAdminUsername);
    assertEquals("BOOTSTRAP_CONFLICT", failure.getCode());
    assertEquals(409, failure.getStatus());
    assertFalse(failure.getMessage().contains("private"));
  }

  /** 只替换目标账号，保留其来源外键。 */
  private void rejectAccountChange(
      InitializationState.Account original,
      String username,
      Long department,
      String code,
      int roles) {
    List<InitializationState.Account> accounts = new ArrayList<>(state.accounts());
    accounts.set(
        accounts.indexOf(original),
        new InitializationState.Account(
            original.id(), username, original.phone(), department, code, roles));
    reject(
        PLAN, new InitializationState(true, state.departments(), accounts, state.sources()), EMPTY);
  }

  /** 首次授权的业务拒绝需使用稳定离线错误码。 */
  private void reject(
      BootstrapPlan plan, InitializationState current, BootstrapPlan.Catalog catalog) {
    assertEquals(
        "BOOTSTRAP_CONFLICT",
        assertThrows(
                InitializationViolation.class,
                () -> InitialAuthorizationPolicy.validate(plan, current, catalog))
            .code());
  }
}
