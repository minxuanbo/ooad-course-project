package com.municipal.rbaccore.service.fullpower.application.support;

import com.municipal.rbaccore.service.fullpower.domain.model.*;
import com.municipal.rbaccore.service.fullpower.domain.model.policy.OrganizationPolicy;
import com.municipal.rbaccore.service.fullpower.domain.repository.UserRepository;
import com.municipal.rbaccore.service.port.department.DepartmentType;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.ManagementAuthorization;
import com.municipal.rbaccore.service.port.security.RbacCatalog.Route;
import com.municipal.rbaccore.service.port.user.DepartmentResult;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 组织用例共用查询结果装配，范围及规则依赖独立领域事实。 */
@Component
@RequiredArgsConstructor
public class FullPowerDepartmentView {
  private final UserRepository users;
  private final ManagementAuthorization authorization;

  /** 部门写入回读按操作者归属聚合，该节点作为结果根。 */
  public View build(User actor, OrganizationFacts facts) {
    return build(actor, facts, actor.department().id());
  }

  /** 目录可从真实组织根投影，操作标记仍受管理子树限制。 */
  public View build(User actor, OrganizationFacts facts, Long rootId) {
    OrganizationFacts.Scope scope = OrganizationPolicy.scope(facts, rootId);
    OrganizationFacts.Statistics statistics = users.statistics(scope);
    Map<Long, Long> counts =
        statistics.directCounts().stream()
            .collect(
                Collectors.toMap(
                    OrganizationFacts.Count::departmentId, OrganizationFacts.Count::directUsers));
    Map<Long, List<Department>> children = new HashMap<>();
    Department root = null;
    for (Department department :
        facts.departments().stream().sorted(Comparator.comparing(Department::id)).toList()) {
      if (!scope.departmentIds().contains(department.id())) continue;
      if (department.id().equals(rootId)) root = department;
      else
        children.computeIfAbsent(department.parentId(), key -> new ArrayList<>()).add(department);
    }
    if (root == null) throw BusinessException.scopeDenied();
    Set<Route> routes = authorization.routes(actor.id());
    DepartmentMaintenance maintenance = new DepartmentMaintenance(actor, facts);
    Capabilities capabilities =
        new Capabilities(
            maintenance,
            routes.contains(new Route("POST", "/api/departments")),
            routes.contains(new Route("PATCH", "/api/departments/{id}")),
            routes.contains(new Route("DELETE", "/api/departments/{id}")),
            facts.roleOwnerIds());
    List<DepartmentResult> tree = new ArrayList<>();
    append(root, null, children, counts, capabilities, tree);
    return new View(tree, statistics.enabled());
  }

  /** 先输出父节点，再递归各直接下级，同时累计各自人数。 */
  private long append(
      Department department,
      Long parent,
      Map<Long, List<Department>> children,
      Map<Long, Long> counts,
      Capabilities capabilities,
      List<DepartmentResult> result) {
    List<Department> descendants = children.getOrDefault(department.id(), List.of());
    long direct = counts.getOrDefault(department.id(), 0L);
    DepartmentResult node = new DepartmentResult();
    node.setId(department.id());
    node.setParentId(parent);
    node.setName(department.name());
    node.setType(DepartmentType.valueOf(department.type().name()));
    node.setDirectUsers(direct);
    OrganizationFacts.Usage usage =
        new OrganizationFacts.Usage(
            direct != 0,
            !descendants.isEmpty(),
            capabilities.roleOwners().contains(department.id()));
    node.setCanCreate(
        capabilities.create() && capabilities.maintenance().canCreateBelow(department));
    node.setCanEdit(capabilities.edit() && capabilities.maintenance().canEdit(department));
    node.setCanDelete(
        capabilities.delete() && capabilities.maintenance().canDelete(department, usage));
    result.add(node);
    long total = direct;
    for (Department child : descendants) {
      total += append(child, department.id(), children, counts, capabilities, result);
    }
    node.setTotalUsers(total);
    return total;
  }

  /** 同一快照读取的部门列表及启用人数。 */
  public record View(List<DepartmentResult> tree, long enabled) {}

  /** 本次查询的可见操作能力，用于生成按钮提示。 */
  private record Capabilities(
      DepartmentMaintenance maintenance,
      boolean create,
      boolean edit,
      boolean delete,
      Set<Long> roleOwners) {}
}
