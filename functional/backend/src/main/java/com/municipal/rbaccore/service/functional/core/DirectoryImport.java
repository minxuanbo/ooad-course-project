package com.municipal.rbaccore.service.functional.core;

import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.importing.ImportPlan.Organization;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 先解析所有组织依赖，再由事务按原表中可建立的顺序写入。 */
public final class DirectoryImport {
  private DirectoryImport() {}

  /** 父节点已先于本节点出现，空父名表示根。 */
  public record Node(String code, String name, String parent, DepartmentType type) {}

  /** 合并的领导行不单建部门。父级缺失或成环时不返回部分计划。 */
  public static Optional<List<Node>> plan(List<Organization> rows, String root) {
    Map<String, Organization> pending = new LinkedHashMap<>();
    rows.stream().filter(row -> row.name().trim().equals(row.targetName()))
        .forEach(row -> pending.put(row.targetName(), row));
    Set<String> known = new HashSet<>();
    List<Node> nodes = new ArrayList<>();
    while (!pending.isEmpty()) {
      int before = pending.size();
      for (String name : List.copyOf(pending.keySet())) {
        Organization row = pending.get(name);
        String parent = row.parent().trim();
        if (!parent.isEmpty() && !known.contains(parent)) continue;
        nodes.add(new Node(row.targetCode(), name, parent, type(name, root)));
        known.add(name);
        pending.remove(name);
      }
      if (pending.size() == before) return Optional.empty();
    }
    return Optional.of(List.copyOf(nodes));
  }

  /** 组织类型按根、分公司、项目、普通部门的优先级判定。 */
  private static DepartmentType type(String name, String root) {
    if (name.equals(root)) return DepartmentType.HEADQUARTERS;
    if (name.endsWith("分公司")) return DepartmentType.COMPANY;
    return name.contains("项目") ? DepartmentType.PROJECT : DepartmentType.DEPARTMENT;
  }
}
