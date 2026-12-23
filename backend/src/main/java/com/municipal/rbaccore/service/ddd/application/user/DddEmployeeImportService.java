package com.municipal.rbaccore.service.ddd.application.user;

import com.municipal.rbaccore.service.ddd.application.support.DddRequestAccess;
import com.municipal.rbaccore.service.ddd.application.support.DddScope;
import com.municipal.rbaccore.service.ddd.application.support.DddWrite;
import com.municipal.rbaccore.service.ddd.domain.model.Department;
import com.municipal.rbaccore.service.ddd.domain.model.EmployeeBatch;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.PasswordHashing;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Directory;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Option;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Row;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 编排当前请求的组织范围、员工登记批次和事务，不沿用此前的预检结果。 */
@Service
@RequiredArgsConstructor
@Transactional
public class DddEmployeeImportService implements EmployeeImportUseCase {
  private final DddRequestAccess requests;
  private final DddScope scope;
  private final DddWrite writes;
  private final EmployeeWorkbook workbook;
  private final UserRepository users;
  private final PasswordHashing encoder;

  /** 只在当前组织范围内生成部门目录。 */
  @Override
  public byte[] template(String header) {
    return workbook.template(directory(allowed(requests.require(header))).labels());
  }

  /** 映射表格行并核对本次批次，不执行写入。 */
  @Override
  public Preview preview(String header, byte[] content) {
    CurrentIdentity actor = requests.require(header);
    List<Row> rows = workbook.parse(content);
    return report(rows.size(), assess(actor, rows));
  }

  /** 持有根锁后重新获取授权和组织事实，登记与保存共用同一事务。 */
  @Override
  public int confirm(String header, byte[] content, String initialPassword) {
    List<Row> rows = workbook.parse(content);
    return writes.scoped(header, actor -> {
      EmployeeBatch.Assessment result = assess(actor, rows);
      report(rows.size(), result).requireValid();
      users.createAll(result.enroll(() -> encoder.encode(initialPassword)));
      return rows.size();
    });
  }

  /** 将本次允许的部门选项解析为领域引用，不能解析的行交给批次拒绝。 */
  private EmployeeBatch.Assessment assess(CurrentIdentity actor, List<Row> rows) {
    Map<Long, Department> allowed = allowed(actor);
    Directory directory = directory(allowed);
    List<EmployeeBatch.Applicant> applicants = rows.stream().map(row ->
        new EmployeeBatch.Applicant(row.row(), row.username(), row.name(),
            allowed.get(directory.ids().get(row.department())), row.optionalPhone(),
            row.optionalPosition(), row.formatError())).toList();
    EmployeeBatch batch = new EmployeeBatch(applicants);
    return batch.assess(users.occupied(batch.identifiers()));
  }

  /** 解析范围一次，同一批次内不逐行加载部门。 */
  private Map<Long, Department> allowed(CurrentIdentity actor) {
    OrganizationFacts facts = scope.facts();
    Set<Long> ids = scope.filter(facts, actor.departmentId(), null).departmentIds();
    return facts.departments().stream()
        .filter(item -> !item.deleted() && ids.contains(item.id()))
        .collect(Collectors.toMap(Department::id, Function.identity()));
  }

  /** 将可用部门的名称和编号投影为表格选项。 */
  private Directory directory(Map<Long, Department> allowed) {
    return new Directory(allowed.values().stream()
        .map(item -> new Option(item.id(), item.name(), item.parentId())).toList());
  }

  /** 只传递错误行号、工号和应更正的问题。 */
  private Preview report(int total, EmployeeBatch.Assessment result) {
    return new Preview(total, result.problems().stream()
        .map(problem -> new Problem(problem.row(), problem.username(), problem.message())).toList());
  }
}
