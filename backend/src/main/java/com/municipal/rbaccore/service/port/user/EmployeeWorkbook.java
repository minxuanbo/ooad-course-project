package com.municipal.rbaccore.service.port.user;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 员工批量导入的表格边界，仅传递单元格值和模板部门选项。 */
public interface EmployeeWorkbook {
  /** 保留实际工作表行号，校验失败时可直接定位原行。 */
  record Row(int row, String username, String name, String department, String phone, String position) {
    /** 与单建表单保持一致，空白手机号和岗位按未填写处理。 */
    public String optionalPhone() {
      return phone.isBlank() ? null : phone;
    }

    /** 岗位不会决定角色。 */
    public String optionalPosition() {
      return position.isBlank() ? null : position;
    }

    /** 本行可用于登录的不同标识，同一账号允许工号与手机号一致。 */
    public Set<String> identifiers() {
      return phone.isBlank() || phone.equals(username) ? Set.of(username) : Set.of(username, phone);
    }

    /** 只核对表格字段格式，不处理组织或授权决策。 */
    public String formatError() {
      if (username.isBlank() || username.length() > 100) return "工号须填写 1 至 100 个字符";
      if (name.isBlank() || name.length() > 100) return "姓名须填写 1 至 100 个字符";
      if (department.isBlank()) return "请从模板中选择所属部门";
      if (phone.length() > 32) return "手机号码不能超过 32 个字符";
      if (position.length() > 191) return "岗位不能超过 191 个字符";
      return null;
    }
  }

  /** 只渲染调用方已经筛选的部门，附带末级编号以区分同名节点。 */
  record Option(Long id, String name, Long parentId) {
    /** 在给定选项内拼接可见路径，不追加范围外的组织信息。 */
    private String label(Map<Long, Option> options) {
      ArrayDeque<String> names = new ArrayDeque<>();
      Set<Long> seen = new HashSet<>();
      Option current = this;
      while (current != null && seen.add(current.id())) {
        names.addFirst(current.name());
        current = current.parentId() == null ? null : options.get(current.parentId());
      }
      return String.join(" / ", names) + "（#" + id + "）";
    }
  }

  /** 模板展示和上传反查使用同一文本格式，部门变更后旧选项不再匹配。 */
  record Directory(Map<String, Long> ids) {
    /** 通过部门编号拼接路径，避免仅按名字匹配。 */
    public Directory(List<Option> options) {
      this(index(options.stream().collect(Collectors.toMap(Option::id, Function.identity()))));
    }

    /** 保持下载顺序稳定。 */
    public List<String> labels() {
      return ids.keySet().stream().sorted().toList();
    }

    /** 生成模板标签到实际编号的单值索引。 */
    private static Map<String, Long> index(Map<Long, Option> options) {
      return options.values().stream()
          .collect(Collectors.toUnmodifiableMap(option -> option.label(options), Option::id));
    }
  }

  /** 根据当前操作者可管理的部门生成模板。 */
  byte[] template(List<String> departments);

  /** 读取员工信息，不接收口令和角色。 */
  List<Row> parse(byte[] content);
}
