package com.municipal.rbaccore.service.structured.user;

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
import com.municipal.rbaccore.service.structured.security.StructuredDepartmentScopeService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 复用人员写入的根锁和鉴权，文件内容只在本次调用内有效。 */
@Service
@RequiredArgsConstructor
@Transactional
public class StructuredEmployeeImportService implements EmployeeImportUseCase {
  private final StructuredUserManagementService management;
  private final StructuredDepartmentScopeService scope;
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

  /** 两次遍历分别建立冲突索引和定位错误行，文件内重复时标出涉及的每一行。 */
  private Preview inspect(List<Row> rows, Directory options) {
    Set<String> identifiers = new HashSet<>();
    Set<String> repeated = new HashSet<>();
    for (Row row : rows) {
      if (row.formatError() != null || !options.ids().containsKey(row.department())) continue;
      for (String identifier : row.identifiers()) {
        if (!identifiers.add(identifier)) repeated.add(identifier);
      }
    }
    Set<String> occupied = users.occupiedIdentifiers(identifiers);
    List<Problem> errors = new ArrayList<>();
    for (Row row : rows) {
      String message = row.formatError();
      if (message == null) {
        if (!options.ids().containsKey(row.department())) {
          message = "所属部门无效或不在管理范围，请重新下载模板选择部门";
        } else if (row.identifiers().stream().anyMatch(repeated::contains)) {
          message = "工号或手机号码与文件中其他行重复";
        } else if (row.identifiers().stream().anyMatch(occupied::contains)) {
          message = "工号或手机号码已被其他账号使用";
        }
      }
      if (message != null) errors.add(new Problem(row.row(), row.username(), message));
    }
    return new Preview(rows.size(), List.copyOf(errors));
  }
}
