package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.ImportPolicy;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 用最小组织、员工及独立管理员核对 FullPower 导入计划的绑定条件。 */
class R44FullPowerImportPolicyTest {
  private final ImportManifest.Organization root =
      new ImportManifest.Organization(2, "总公司", "负责人", "", "总公司", "root");
  private final ImportManifest.Person person =
      new ImportManifest.Person(2, "职员", "001", "总公司", "总公司", "员工", "001", "总公司");
  private final ImportManifest input =
      new ImportManifest(List.of(root), List.of(person), "org", "people");
  private final List<Department> departments =
      List.of(new Department(1L, "root", "总公司", null, Department.Type.HEADQUARTERS, false));
  private final InitializationState.Account employee =
      new InitializationState.Account(1L, "001", "001", 1L, "root", 0);
  private final InitializationState.Account admin =
      new InitializationState.Account(2L, "admin", " ", 1L, "root", 0);
  private final List<InitializationState.Source> rows =
      List.of(
          new InitializationState.Source(
              InitializationState.Kind.ORGANIZATION, "总公司", "org", 2, root.cells(), 1L, null),
          new InitializationState.Source(
              InitializationState.Kind.EMPLOYEE, "001", "people", 2, person.cells(), null, 1L),
          new InitializationState.Source(
              InitializationState.Kind.BOOTSTRAP, "admin", null, null, List.of(), null, 2L));

  /** 同目标只创建一次，子部门先出现也要等待父节点。 */
  @Test
  @DisplayName("TC-R44 FullPower 乱序层级合并重复目标，无法建立父链则拒绝导入")
  void R44_OrdersDistinctTargetsAndRejectsOrphans() {
    ImportManifest.Organization child =
        new ImportManifest.Organization(3, "工程部", "负责人", "总公司", "工程部", "engineering");
    ImportManifest reversed =
        new ImportManifest(List.of(child, root, root), List.of(), "org", "people");
    assertEquals(
        List.of("root", "engineering"),
        ImportPolicy.batch(reversed, List.of(), "admin").departments().stream()
            .map(ImportBatch.DepartmentSeed::code)
            .toList());
    ImportManifest orphan = new ImportManifest(List.of(child), List.of(), "org", "people");
    reject("ORGANIZATION_INVALID", () -> ImportPolicy.batch(orphan, List.of(), "admin"));
  }

  /** 首次导入不能认领已有组织，复核则必须找到原账号及对应来源。 */
  @Test
  @DisplayName("TC-R44 FullPower 拒绝无来源组织及缺失的员工、管理员或来源键")
  void R44_RequiresEachOriginalBinding() {
    reject(
        "TARGET_NOT_EMPTY",
        () ->
            ImportPolicy.existing(
                input, new InitializationState(true, departments, List.of(), List.of()), "admin"));
    reject(
        "TARGET_NOT_EMPTY",
        () ->
            ImportPolicy.existing(
                input,
                new InitializationState(true, List.of(), List.of(employee), List.of()),
                "admin"));
    InitializationState.Account changedAdmin =
        new InitializationState.Account(3L, "admin", null, 1L, "root", 0);
    InitializationState.Account changedEmployee =
        new InitializationState.Account(4L, "001", null, 1L, "root", 0);
    for (List<InitializationState.Account> remaining :
        List.of(
            List.of(employee),
            List.of(admin),
            List.of(employee, changedAdmin),
            List.of(admin, changedEmployee))) {
      reject(
          "SOURCE_CHANGED",
          () ->
              ImportPolicy.existing(
                  input, new InitializationState(true, departments, remaining, rows), "admin"));
    }
    List<InitializationState.Source> mismatched =
        List.of(
            rows.getFirst(),
            rows.getLast(),
            new InitializationState.Source(
                InitializationState.Kind.EMPLOYEE, "other", "people", 2, person.cells(), null, 1L));
    reject(
        "SOURCE_MAPPING_INCOMPLETE",
        () ->
            ImportPolicy.inspect(
                input,
                new InitializationState(true, departments, List.of(employee, admin), mismatched)));
  }

  /** 同一账号可共用手机号与工号，空白手机号不参与跨账号冲突比较。 */
  @Test
  @DisplayName("TC-R44 FullPower 同人登录标识重合允许，跨人重合拒绝")
  void R44_ChecksIdentifierOwnership() {
    InitializationState complete =
        new InitializationState(true, departments, List.of(employee, admin), rows);
    assertEquals(0, ImportPolicy.existing(input, complete, "admin").created());
    reject(
        "IDENTIFIER_CONFLICT",
        () ->
            ImportPolicy.validateIdentifiers(
                List.of(
                    new ImportPolicy.Identity("001", null),
                    new ImportPolicy.Identity("002", "001"))));
  }

  /** 核对具体拒绝原因，防止不相关的前置错误掩盖来源异常。 */
  private void reject(String code, Executable attempt) {
    assertEquals(code, assertThrows(InitializationViolation.class, attempt).code());
  }
}
