package com.municipal.rbaccore.service.functional.user;

import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.DepartmentJpaRepository;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.PasswordHashing;
import com.municipal.rbaccore.service.port.user.EmployeeImportUseCase;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Directory;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Option;
import com.municipal.rbaccore.service.port.user.EmployeeWorkbook.Row;
import com.municipal.rbaccore.service.functional.security.FunctionalDepartmentScopeService;
import com.municipal.rbaccore.service.functional.core.EmployeeImportDecision;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 复用人员写入的根锁和鉴权，文件内容只在本次调用内有效。 */
@Service
@RequiredArgsConstructor
@Transactional
public class FunctionalEmployeeImportService implements EmployeeImportUseCase {
  private final FunctionalUserManagementService management;
  private final FunctionalDepartmentScopeService scope;
  private final DepartmentJpaRepository departments;
  private final UserJpaRepository users;
  private final EmployeeWorkbook workbook;
  private final PasswordHashing encoder;

  /** 只输出当前可管理的有效部门。 */
  @Override
  public byte[] template(String header) {
    return workbook.template(directory(management.reauthenticate(header)).labels());
  }

  /** 预检不修改账号，不保留可绕过确认阶段校验的令牌。 */
  @Override
  public Preview preview(String header, byte[] content) {
    Directory options = directory(management.reauthenticate(header));
    return inspect(workbook.parse(content), options);
  }

  /** 文件解析独立于数据库，所有依赖当前数据的校验在锁内重做。 */
  @Override
  public int confirm(String header, byte[] content, String initialPassword) {
    List<Row> rows = workbook.parse(content);
    return management.write(header, actor -> {
      Directory options = directory(actor);
      inspect(rows, options).requireValid();
      List<UserEntity> employees = rows.stream()
          .map(row -> employee(row, options.ids().get(row.department()), initialPassword)).toList();
      users.saveAllAndFlush(employees);
      return employees.size();
    });
  }

  /** 以选项的完整标签匹配部门，手工输入任意编号不会扩大范围。 */
  private Directory directory(CurrentIdentity actor) {
    return new Directory(departments.findAllById(scope.allowedIds(actor)).stream()
        .filter(node -> !node.isDeleted())
        .map(node -> new Option(node.getId(), node.getName(),
            node.getParent() == null ? null : node.getParent().getId()))
        .toList());
  }

  /** 每人独立生成口令哈希，持久化监听器负责资料加密和完整性签名。 */
  private UserEntity employee(Row row, Long department, String password) {
    UserEntity employee = new UserEntity(row.username(), encoder.encode(password), row.name(),
        departments.getReferenceById(department), true);
    employee.updateProfile(row.optionalPhone(), row.optionalPosition());
    return employee;
  }

  /** 读取一次占用集合，再由纯函数计算所有行的预检结果。 */
  private Preview inspect(List<Row> rows, Directory options) {
    EmployeeImportDecision decision = new EmployeeImportDecision(rows, options);
    Set<String> occupied = users.occupiedIdentifiers(decision.identifiers());
    return decision.evaluate(occupied);
  }
}
