package com.municipal.rbaccore.r25;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.repository.ConstraintRelationQueries;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Definition;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase.Relation;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import com.municipal.rbaccore.shared.ProtectedFixtureData;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 从真实 HTTP 和 MySQL 核对两类角色约束及原子保存。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import({RoleManagementHttpFixture.LockFixtures.class, ConstraintExtensionFixture.class})
class R25RoleConstraintHttpTest extends RoleManagementHttpFixture {
  private static final String PARENTS = ROLES + "/%d/parents";
  private static final String DEPARTMENT = "/api/departments/%d";
  private static final String TRANSFER = USERS + "/%d/department";
  private static final String CONSTRAINTS = "/api/role-constraints";

  @PersistenceContext
  private EntityManager entityManager;

  /** 管理员保留两项权限，排除仅针对主体，受限角色仍需合并父链。 */
  @Test
  @DisplayName("TC-R25 排除管理员后互斥只约束其他角色，扩大范围冲突须回滚")
  void R25_excludesAdminAndChecksInheritedPermissions() throws Exception {
    String admin = token("t09-admin");
    long a = permissionIds.get("rbac.roles.constraints.create");
    long b = permissionIds.get("rbac.users.read");
    long child = create(admin, "limited", "受限角色");
    long parent = create(admin, "provider", "父角色");
    grant(admin, parent, List.of(a));
    grant(admin, child, List.of(b));
    Map<String, Object> input = new LinkedHashMap<>(Map.of(
        "name", "职责分离", "type", "MUTEX", "relation", "ROLE_PERMISSION",
        "memberIds", List.of(a, b)));
    assertError(request("POST", CONSTRAINTS, admin, input), 409, "RBAC_CONSTRAINT_VIOLATION");
    input.put("scope", "EXCLUDE");
    input.put("scopeIds", List.of(adminRoleId));
    JsonNode saved = success(request("POST", CONSTRAINTS, admin, input), 201);
    assertEquals("EXCLUDE", saved.at("/definition/scope").asText());
    assertEquals(adminRoleId, saved.at("/definition/scopeIds/0").asLong());
    assertThat(saved.path("scopeLabels").path(String.valueOf(adminRoleId)).asText()).isNotBlank();
    String path = CONSTRAINTS + "/" + saved.path("id").asLong();
    assertError(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of(parent))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    input.put("scope", "ALL");
    input.put("scopeIds", List.of());
    assertError(request("PUT", path, admin, input), 409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals("EXCLUDE", success(request("GET", CONSTRAINTS, admin, null), 200)
        .at("/items/0/definition/scope").asText());
    input.put("scope", "INCLUDE");
    input.put("scopeIds", List.of(child));
    success(request("PUT", path, admin, input), 200);
    grant(admin, parent, List.of(a, b));
    assertError(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of(parent))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    input.put("scope", "EXCLUDE");
    input.put("scopeIds", List.of(adminRoleId, parent));
    success(request("PUT", path, admin, input), 200);
    assertError(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of(parent))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertError(request("PUT", selected(child), admin, Map.of("ids", List.of(a, b))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(List.of(b), savedIds(child));
  }

  /** 按主体选择员工，验证指定与排除互为对照，不能用角色编号代替员工编号。 */
  @Test
  @DisplayName("TC-R25 员工范围下共现只约束指定或未排除的员工")
  void R25_employeeSelectionAndExclusion() throws Exception {
    String admin = token("t09-admin");
    long trigger = create(admin, "shift", "排班");
    long required = create(admin, "qualified", "资格");
    long base = account("inside", childId, List.of());
    long otherBase = account("outside", childId, List.of());
    long inside = user("inside");
    long outside = user("outside");
    Map<String, Object> input = new LinkedHashMap<>(Map.of(
        "name", "排班资格", "type", "COREQUISITE", "relation", "USER_ROLE",
        "memberIds", List.of(trigger), "requiredIds", List.of(required),
        "scope", "INCLUDE", "scopeIds", List.of(inside)));
    JsonNode item = success(request("POST", CONSTRAINTS, admin, input), 201);
    String path = CONSTRAINTS + "/" + item.path("id").asLong();
    assertTrue(item.path("scopeLabels").isEmpty());
    assignments(admin, outside, List.of(otherBase, trigger));
    rejectedAssignments(admin, inside, List.of(base, trigger));
    input.put("scope", "EXCLUDE");
    assertError(request("PUT", path, admin, input), 409, "RBAC_CONSTRAINT_VIOLATION");
    assignments(admin, outside, List.of(otherBase));
    success(request("PUT", path, admin, input), 200);
    assignments(admin, inside, List.of(base, trigger));
    rejectedAssignments(admin, outside, List.of(otherBase, trigger));
    input.remove("scopeIds");
    input.remove("scope");
    assertError(request("PUT", path, admin, input), 400, "INVALID_ARGUMENT");
    assertEquals("EXCLUDE", success(request("GET", CONSTRAINTS, admin, null), 200)
        .at("/items/0/definition/scope").asText());
    input.put("scope", "ALL");
    assignments(admin, inside, List.of(base, trigger, required));
    success(request("PUT", path, admin, input), 200);
    input.remove("scope");
    success(request("PUT", path, admin, input), 200);
  }

  /** 迁入时按写后部门计算，不能借调动规避部门下级的角色限制。 */
  @Test
  @DisplayName("TC-R25 部门及下级基数限制、调动回滚和空部门引用保护")
  void R25_departmentSubtreeFollowsTransfers() throws Exception {
    String admin = token("t09-admin");
    long a = create(admin, "first", "首岗");
    long b = create(admin, "second", "次岗");
    long base = account("transfer", rootId, List.of());
    jdbc.update("UPDATE roles SET management_level=1 WHERE id=?", base);
    long uid = user("transfer");
    assignments(admin, uid, List.of(a, b));
    Map<String, Object> input = new LinkedHashMap<>(Map.of(
        "name", "部门兼岗", "type", "CARDINALITY", "relation", "USER_ROLE",
        "memberIds", List.of(a, b), "maximum", 1, "scope", "DEPARTMENT",
        "scopeIds", List.of(childId)));
    jdbc.update("UPDATE users SET department_id=? WHERE id=?", childId, uid);
    assertError(request("POST", CONSTRAINTS, admin, input), 500, "PERSONNEL_DATA_INVALID");
    assertEquals(0, count(admin));
    jdbc.update("UPDATE users SET department_id=? WHERE id=?", rootId, uid);
    JsonNode item = success(request("POST", CONSTRAINTS, admin, input), 201);
    String path = CONSTRAINTS + "/" + item.path("id").asLong();
    assertError(request("DELETE", DEPARTMENT.formatted(childId), admin, null),
        409, "CONSTRAINT_SCOPE_IN_USE");
    assertError(request("PUT", TRANSFER.formatted(uid), admin, Map.of("departmentId", childId)),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(rootId, jdbc.queryForObject("SELECT department_id FROM users WHERE id=?", Long.class, uid));
    assignments(admin, uid, List.of(a));
    success(request("PUT", TRANSFER.formatted(uid), admin, Map.of("departmentId", childId)), 200);
    for (List<Long> targets : List.of(List.of(rootId), List.of(rootId, childId))) {
      input.put("scopeIds", targets);
      success(request("PUT", path, admin, input), 200);
      rejectedAssignments(admin, uid, List.of(a, b));
    }
    removeRules(admin);
    assignments(admin, uid, List.of(a, b));
  }

  /** 非法组合不得静默扩大为全局，未使用的范围角色在解除引用后才可删除。 */
  @Test
  @DisplayName("TC-R25 拒绝错误范围、重复及失效编号并保护适用角色")
  void R25_scopeInputAndRoleDeletion() throws Exception {
    String admin = token("t09-admin");
    long role = create(admin, "reserved", "范围引用");
    Map<String, Object> input = new LinkedHashMap<>(Map.of(
        "name", "误选保护", "type", "MUTEX", "relation", "ROLE_PERMISSION",
        "memberIds", List.of(permissionIds.get("rbac.users.read"), permissionIds.get("rbac.login"))));
    input.put("scope", null);
    assertError(request("POST", CONSTRAINTS, admin, input), 400, "INVALID_ARGUMENT");
    input.put("scopeIds", List.of(role));
    for (String scope : List.of("DEPARTMENT", "ALL", "UNKNOWN")) {
      input.put("scope", scope);
      assertError(request("POST", CONSTRAINTS, admin, input), 400, "INVALID_ARGUMENT");
    }
    input.put("scope", "INCLUDE");
    for (List<?> ids : List.of(List.of(), List.of(0), List.of(role, role), List.of(999999999L),
        java.util.stream.LongStream.rangeClosed(1, 65).boxed().toList())) {
      input.put("scopeIds", ids);
      assertError(request("POST", CONSTRAINTS, admin, input), 400, "INVALID_ARGUMENT");
    }
    input.remove("scopeIds");
    assertError(request("POST", CONSTRAINTS, admin, input), 400, "INVALID_ARGUMENT");
    assertEquals(0, count(admin));
    List<Long> targets = new ArrayList<>(List.of(role));
    for (int index = 1; index < 64; index++) {
      targets.add(legacyDepartmentRole("scope-" + index, "测试岗位" + index, childId));
    }
    input.put("scopeIds", targets);
    JsonNode saved = success(request("POST", CONSTRAINTS, admin, input), 201);
    assertEquals(64, saved.at("/definition/scopeIds").size());
    assertEquals(64, saved.path("scopeLabels").size());
    input.put("scope", "ALL");
    input.put("scopeIds", null);
    String path = CONSTRAINTS + "/" + saved.path("id").asLong();
    assertError(request("PUT", path, admin, input), 400, "INVALID_ARGUMENT");
    assertEquals(64, success(request("GET", CONSTRAINTS, admin, null), 200)
        .at("/items/0/definition/scopeIds").size());
    assertError(request("DELETE", ROLES + "/" + role, admin, null), 409, "ROLE_IN_USE");
    removeRules(admin);
    assertEquals(204, request("DELETE", ROLES + "/" + role, admin, null).getStatusCode().value());
  }

  /** 管理规则时只描述冲突成员，只有人员操作可以在提示中定位到具体员工。 */
  @Test
  @DisplayName("TC-R25 约束冲突在无请求上下文和规则管理入口均不披露员工姓名")
  void R25_disclosesEmployeeOnlyInPersonnelContext() {
    long role = account("employee-conflict", childId, List.of());
    long employee = user("employee-conflict");
    Definition rule = new Definition("职责互斥", Relation.USER_ROLE, "MUTEX",
        List.of(role, adminRoleId), List.of(), null, null);
    RequestContext context = mock(RequestContext.class);
    ConstraintRelationQueries queries =
        new ConstraintRelationQueries(entityManager, protection, Optional.of(context));
    assertThat(queries.conflictNames(rule, employee, Set.of(role)).employee()).isNull();
    when(context.operation())
        .thenReturn(new RequestContext.Operation("POST", CONSTRAINTS));
    assertThat(queries.conflictNames(rule, employee, Set.of(role)).employee()).isNull();
    when(context.operation())
        .thenReturn(new RequestContext.Operation("POST", USERS));
    assertEquals("employee-conflict", queries.conflictNames(rule, employee, Set.of(role)).employee());
  }

  /** 多个触发成员是任选其一，不能要求同时持有全部触发角色才校验共现。 */
  @Test
  @DisplayName("TC-R25 共现规则明确说明任一触发角色都需要配套角色")
  void R25_anyTriggerRequiresCompanion() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "first-duty", "早班");
    long second = create(admin, "second-duty", "晚班");
    long required = create(admin, "required-duty", "值班员");
    JsonNode saved = success(submit(admin, "USER_ROLE", "COREQUISITE",
        List.of(first, second), List.of(required), null, null), 201);
    assertThat(saved.path("description").asText()).contains("早班", "晚班", "中的任一项", "值班员");
    long base = account("duty-employee", childId, List.of());
    long employee = user("duty-employee");
    for (long trigger : List.of(first, second)) {
      assertConflict(request("PUT", userRoles(employee), admin, Map.of("ids", List.of(base, trigger))),
          "USER_ROLE", List.of(trigger, required), "缺少", "值班员");
      assertEquals(List.of(base), assigned(employee));
    }
  }

  /** 保存一项最小规则后从同一入口回读数据库事实。 */
  @Test
  @DisplayName("TC-R25-A 配置并回读用户角色互斥规则")
  void R25_ConfiguresUserRoleExclusion() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-first", "职责甲");
    long second = create(admin, "r36-second", "职责乙");
    JsonNode created = success(
        request("POST", CONSTRAINTS, admin, Map.of(
            "name", "互斥职责",
            "relation", "USER_ROLE",
            "type", "MUTEX",
            "memberIds", List.of(first, second))),
        201);
    JsonNode rules = success(request("GET", CONSTRAINTS, admin, null), 200).path("items");
    assertEquals(created.path("id").asLong(), rules.get(0).path("id").asLong());
    assertEquals("MUTEX", rules.get(0).path("definition").path("type").asText());
    assertThat(rules.get(0).path("description").asText())
        .isEqualTo(created.path("description").asText()).contains("职责甲", "职责乙", "最多");
    assertEquals("职责甲", created.path("memberLabels").path(Long.toString(first)).asText());
    assertEquals(2, rules.get(0).path("memberLabels").size());
    JsonNode beyond = success(
        request("GET", CONSTRAINTS + "?page=2147483647&size=100", admin, null), 200);
    assertEquals(0, beyond.path("items").size());
    assertEquals(1, beyond.path("total").asLong());
    long third = create(admin, "r36-third", "职责丙");
    rule(admin, "USER_ROLE", "CARDINALITY", List.of(first, second, third), List.of(), 2, 3);
    JsonNode filtered = success(request("GET", CONSTRAINTS
        + "?keyword=INAL&relation=USER_ROLE&type=CARDINALITY&page=0&size=1", admin, null), 200);
    assertEquals(1, filtered.path("total").asLong());
    assertThat(filtered.at("/items/0/description").asText())
        .contains("职责甲", "职责乙", "职责丙", "可不选", "至少拥有 2 个", "最多拥有 3 个");
    for (String query : List.of("?keyword=missing", "?type=COREQUISITE", "?relation=ROLE_PERMISSION",
        "?keyword=%25", "?type=MUTEX&page=2147483647&size=100&keyword=missing")) {
      assertEquals(0, success(request("GET", CONSTRAINTS + query, admin, null), 200)
          .path("total").asLong());
    }
    for (String query : List.of("?relation=UNKNOWN", "?type=wrong", "?keyword=" + "x".repeat(101))) {
      assertError(request("GET", CONSTRAINTS + query, admin, null), 400, "INVALID_ARGUMENT");
    }
  }

  /** 对同一员工核对基数、互斥、共现的成功边界及失败后保留原集合。 */
  @Test
  @DisplayName("TC-R25-B 用户角色关系覆盖三种规则及批量授权回滚")
  void R25_UserRolesEnforceAllTypes() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-role-a", "职责甲");
    long second = create(admin, "r36-role-b", "职责乙");
    long third = create(admin, "r36-role-c", "职责丙");
    long base = account("r36-employee", childId, List.of());
    long employee = user("r36-employee");
    rule(admin, "USER_ROLE", "CARDINALITY", List.of(first, second, third), List.of(), 2, 2);
    String assignment = userRoles(employee);
    assertConflict(request("PUT", assignment, admin,
        Map.of("ids", List.of(base, first), "expectedIds", List.of(base))),
        "USER_ROLE", List.of(first), "r36-employee", "至少", "2", "1", "补选");
    assertEquals(List.of(base), assigned(employee));
    success(
        request(
            "PUT", assignment, admin,
            Map.of("ids", List.of(base, first, second), "expectedIds", List.of(base))),
        200);
    assertConflict(request("PUT", assignment, admin, Map.of("ids", List.of(base, first, second, third))),
        "USER_ROLE", List.of(first, second, third), "最多", "2", "3", "取消");
    assertEquals(List.of(first, second, base), assigned(employee));
    assignments(admin, employee, List.of(base));
    removeRules(admin);

    rule(admin, "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null);
    assignments(admin, employee, List.of(base, first));
    assertConflict(request("PUT", assignment, admin, Map.of("ids", List.of(base, first, second))),
        "USER_ROLE", List.of(first, second), "r36-employee", "职责甲", "职责乙", "不能同时", "取消");
    assertEquals(List.of(first, base), assigned(employee));
    removeRules(admin);
    assignments(admin, employee, List.of(base));

    rule(admin, "USER_ROLE", "COREQUISITE", List.of(first), List.of(second, third), null, null);
    assertConflict(request("PUT", assignment, admin, Map.of("ids", List.of(base, first, second))),
        "USER_ROLE", List.of(first, third), "职责甲", "职责丙", "缺少");
    assignments(admin, employee, List.of(base, first, second, third));
    rejectedAssignments(admin, employee, List.of(base, first, third));
    assignments(admin, employee, List.of(base, second));
  }

  /** 共现是有方向的依赖，移除必需角色后若仍持有触发角色，整组撤销必须回滚。 */
  @Test
  @DisplayName("TC-R25-P 用户持有角色 A 必须同时持有 B，单独持有 B 合法")
  void R25_userRequiresCompanionRoleInOneDirection() throws Exception {
    String admin = token("t09-admin");
    long trigger = create(admin, "r36-trigger", "触发角色");
    long required = create(admin, "r36-required", "必需角色");
    long base = account("r36-holder-user", childId, List.of());
    long employee = user("r36-holder-user");
    rule(admin, "USER_ROLE", "COREQUISITE", List.of(trigger), List.of(required), null, null);

    rejectedAssignments(admin, employee, List.of(base, trigger));
    assignments(admin, employee, List.of(base, required));
    assertEquals(Set.of(base, required), Set.copyOf(assigned(employee)));
    assignments(admin, employee, List.of(base, trigger, required));
    rejectedAssignments(admin, employee, List.of(base, trigger));
    assertEquals(Set.of(base, trigger, required), Set.copyOf(assigned(employee)));
    assignments(admin, employee, List.of(base));
    assertEquals(List.of(base), assigned(employee));
  }

  /** 相同 API 的不同权限仍按权限编号检查，不能用触发项替代必需项。 */
  @Test
  @DisplayName("TC-R25-Q 角色拥有权限 A 必须同时拥有 B，单独拥有 B 合法")
  void R25_roleRequiresCompanionPermissionInOneDirection() throws Exception {
    String admin = token("t09-admin");
    long trigger = alternativePermission("r36-trigger", "rbac.users.read");
    long required = alternativePermission("r36-required", "rbac.users.read");
    long role = create(admin, "r36-holder", "受限角色");
    rule(admin, "ROLE_PERMISSION", "COREQUISITE", List.of(trigger), List.of(required), null, null);

    Map<String, List<Long>> onlyTrigger = Map.of("ids", List.of(trigger));
    assertError(request("PUT", selected(role), admin, onlyTrigger),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(List.of(), savedIds(role));
    grant(admin, role, List.of(required));
    assertEquals(List.of(required), savedIds(role));
    grant(admin, role, List.of(trigger, required));
    assertError(request("PUT", selected(role), admin, onlyTrigger),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(Set.of(trigger, required), Set.copyOf(savedIds(role)));
    grant(admin, role, List.of());
    assertEquals(List.of(), savedIds(role));
  }

  /** 角色与权限的三组规约使用同一 HTTP 契约，拒绝继承绕过。 */
  @Test
  @DisplayName("TC-R25-C 角色权限关系覆盖三种规则、父链和回滚")
  void R25_RolePermissionsEnforceAllTypes() throws Exception {
    String admin = token("t09-admin");
    long first = alternativePermission("r36-permission-a", "rbac.users.read");
    long second = alternativePermission("r36-permission-b", "rbac.users.read");
    long third = alternativePermission("r36-permission-c", "rbac.users.read");
    long child = create(admin, "r36-child", "继承角色");
    long parent = create(admin, "r36-parent", "父角色");
    grant(admin, parent, List.of(second));
    rule(admin, "ROLE_PERMISSION", "CARDINALITY", List.of(first, second, third), List.of(), 1, 2);
    success(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of(parent))), 200);
    grant(admin, child, List.of(first));
    assertConflict(request("PUT", selected(child), admin, Map.of("ids", List.of(first, third))),
        "ROLE_PERMISSION", List.of(first, second, third), "继承角色", "父角色", "r36-permission-b", "继承自");
    assertEquals(List.of(first), savedIds(child));
    removeRules(admin);

    assertError(submit(admin, "ROLE_PERMISSION", "MUTEX",
        List.of(first, second), List.of(), null, null), 409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(0, count(admin));
    grant(admin, child, List.of());
    rule(admin, "ROLE_PERMISSION", "MUTEX", List.of(first, second), List.of(), null, null);
    assertError(request("PUT", selected(child), admin, Map.of("ids", List.of(first))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(List.of(), savedIds(child));
    removeRules(admin);

    rule(admin, "ROLE_PERMISSION", "COREQUISITE", List.of(first), List.of(second), null, null);
    grant(admin, child, List.of(first));
    assertError(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of())),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(List.of(first), savedIds(child));
    assertEquals(parent, success(request("GET", PARENTS.formatted(child), admin, null), 200)
        .path("parents").get(0).path("id").asLong());
    grant(admin, child, List.of());
    success(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of())), 200);
  }

  /** 停用不会删除已配置关系，父链也不能绕开用户角色互斥。 */
  @Test
  @DisplayName("TC-R25-D 用户角色闭包包含配置父链及停用成员")
  void R25_RejectsLatentInheritanceConflict() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-inherited-role", "直接职责");
    long second = create(admin, "r36-disabled-parent", "停用父角色");
    long base = account("r36-assigned", childId, List.of());
    long employee = user("r36-assigned");
    assignments(admin, employee, List.of(base, first));
    success(request("PATCH", role(second), admin, Map.of("enabled", false)), 200);
    rule(admin, "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null);
    assertConflict(request("PUT", PARENTS.formatted(first), admin, Map.of("ids", List.of(second))),
        "USER_ROLE", List.of(first, second), "停用父角色", "继承自", "直接职责");
    assertEquals(0, success(request("GET", PARENTS.formatted(first), admin, null), 200)
        .path("parents").size());
    assertEquals(List.of(first, base), assigned(employee));
  }

  /** 根锁让新增规则与冲突授权只能提交其中一项。 */
  @Test
  @DisplayName("TC-R25-E 规则配置与授权并发只有一种合法提交结果")
  void R25_SerializesRuleAndAssignment() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-race-a", "并发甲");
    long second = create(admin, "r36-race-b", "并发乙");
    long base = account("r36-race", childId, List.of());
    long employee = user("r36-race");
    List<Integer> codes = concurrently(
        () -> submit(admin, "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null),
        () -> request("PUT", userRoles(employee), admin, Map.of("ids", List.of(base, first, second))));
    assertEquals(409, codes.get(1));
    assertTrue(codes.get(0) == 200 || codes.get(0) == 201);
    assertEquals(codes.get(0) == 201 ? 1 : 0, count(admin));
    assertEquals(codes.get(0) == 201 ? List.of(base) : List.of(first, second, base), assigned(employee));
  }

  /** 读取、格式失败、更新与撤销各有独立的稳定行为。 */
  @Test
  @DisplayName("TC-R25-F 权限和输入边界、更新回滚、撤销后重试")
  void R25_ValidatesManagementAndKeepsOldRule() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-update-first", "一");
    long second = create(admin, "r36-update-second", "二");
    long third = create(admin, "r36-update-third", "三");
    long base = account("r36-target", childId, List.of());
    long employee = user("r36-target");
    account("r36-mapped-but-out-of-scope", childId,
        List.of(permissionIds.get("rbac.roles.constraints.read"),
            permissionIds.get("rbac.roles.constraints.create")));
    assertEquals(401, request("GET", CONSTRAINTS, null, null).getStatusCode().value());
    assertEquals(403, request("GET", CONSTRAINTS,
        token("r36-mapped-but-out-of-scope"), null).getStatusCode().value());
    assertEquals(403, rawRequest("POST", CONSTRAINTS,
        token("r36-mapped-but-out-of-scope"), "{").getStatusCode().value());
    assertError(submit(admin, "USER_ROLE", "UNREGISTERED", List.of(first), List.of(), null, null),
        400, "INVALID_ARGUMENT");
    assertError(submit(admin, "USER_ROLE", "MUTEX", List.of(first, first), List.of(), null, null),
        400, "INVALID_ARGUMENT");
    assertError(submit(admin, "USER_ROLE", "CARDINALITY", List.of(first, second), List.of(), 2, 1),
        400, "INVALID_ARGUMENT");
    assertError(submit(admin, "USER_ROLE", "MUTEX", List.of(first, 999999L), List.of(), null, null),
        400, "INVALID_ARGUMENT");

    long id = rule(admin, "USER_ROLE", "MUTEX", List.of(first, third), List.of(), null, null);
    assignments(admin, employee, List.of(base, first, second));
    Map<String, Object> replacement = definition(
        "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null);
    assertError(request("PUT", CONSTRAINTS + "/999999", admin, replacement),
        404, "RESOURCE_NOT_FOUND");
    Map<String, Object> unknownType = new LinkedHashMap<>(replacement);
    unknownType.put("type", "UNREGISTERED");
    assertError(request("PUT", CONSTRAINTS + "/999999", admin, unknownType),
        404, "RESOURCE_NOT_FOUND");
    assertError(request("PUT", CONSTRAINTS + "/" + id, admin, replacement),
        409, "RBAC_CONSTRAINT_VIOLATION");
    success(request("PUT", CONSTRAINTS + "/" + id, admin,
        definition("USER_ROLE", "MUTEX", List.of(second, third), List.of(), null, null)), 200);
    rejectedAssignments(admin, employee, List.of(base, second, third));
    assertEquals(204, request("DELETE", CONSTRAINTS + "/" + id, admin, null).getStatusCode().value());
    assertError(request("DELETE", CONSTRAINTS + "/" + id, admin, null), 404, "RESOURCE_NOT_FOUND");
    assignments(admin, employee, List.of(base, second, third));
  }

  /** 新处理器注册后能配置并执行，无须扩展现有类型分支。 */
  @Test
  @DisplayName("TC-R25-G 独立注册第四种规则即可校验真实授权")
  void R25_RegistersANewRuleType() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-plugin-a", "扩展职责甲");
    long second = create(admin, "r36-plugin-b", "扩展职责乙");
    long base = account("r36-plugin-user", childId, List.of());
    long employee = user("r36-plugin-user");
    rule(admin, "USER_ROLE", "PICK_ODD", List.of(first, second), List.of(), null, null);
    assignments(admin, employee, List.of(first, base));
    rejectedAssignments(admin, employee, List.of(first, second, base));
    assertEquals(List.of(first, base), assigned(employee));
    assertError(submit(admin, "ROLE_PERMISSION", "PICK_ODD",
        List.of(permissionIds.get("rbac.login")), List.of(), 1, null),
        409, "RBAC_CONSTRAINT_VIOLATION");
  }

  /** 父链中的重复角色仍只计一次，撤销必需父链会使配置被拒绝。 */
  @Test
  @DisplayName("TC-R25-K 用户角色继承对基数去重与共现回滚")
  void R25_UserRoleInheritanceCountsEachRoleOnce() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-deduplicated", "共同来源");
    long second = create(admin, "r36-dependency", "必需职责");
    long holder = create(admin, "r36-holder", "持有职责");
    long base = account("r36-parent-user", childId, List.of());
    long employee = user("r36-parent-user");
    assignments(admin, employee, List.of(first, holder, base));
    rule(admin, "USER_ROLE", "CARDINALITY", List.of(first, second), List.of(), 1, 1);
    String parentPath = PARENTS.formatted(holder);
    success(request("PUT", parentPath, admin, Map.of("ids", List.of(first))), 200);
    assertError(request("PUT", parentPath, admin, Map.of("ids", List.of(second))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    removeRules(admin);
    success(request("PUT", parentPath, admin, Map.of("ids", List.of(second))), 200);
    rule(admin, "USER_ROLE", "COREQUISITE", List.of(first), List.of(second), null, null);
    assertError(request("PUT", parentPath, admin, Map.of("ids", List.of())),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(second, success(request("GET", parentPath, admin, null), 200)
        .path("parents").get(0).path("id").asLong());
  }

  /** 角色权限写入和同一约束定义并发操作只能提交一项。 */
  @Test
  @DisplayName("TC-R25-L 角色权限批量配置与新增规则串行")
  void R25_SerializesRolePermissionsAndRules() throws Exception {
    String admin = token("t09-admin");
    long first = alternativePermission("r36-race-p-a", "rbac.users.read");
    long second = alternativePermission("r36-race-p-b", "rbac.users.read");
    long target = create(admin, "r36-race-permissions", "并发权限角色");
    List<Integer> statuses = concurrently(
        () -> submit(admin, "ROLE_PERMISSION", "MUTEX",
            List.of(first, second), List.of(), null, null),
        () -> request("PUT", selected(target), admin, Map.of("ids", List.of(first, second))));
    assertEquals(409, statuses.get(1));
    assertTrue(statuses.get(0) == 200 || statuses.get(0) == 201);
    assertEquals(statuses.get(0) == 201 ? 1 : 0, count(admin));
    assertEquals(statuses.get(0) == 201 ? List.of() : List.of(first, second), savedIds(target));
  }

  /** 入口有权不代表锁后仍有权，撤销实际路由后拒绝写新规则。 */
  @Test
  @DisplayName("TC-R25-M 等待根锁时撤销规则新增权限")
  void R25_RechecksRulePermissionAfterLock() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-revoked-a", "职责一");
    long second = create(admin, "r36-revoked-b", "职责二");
    CountDownLatch reached = new CountDownLatch(1);
    ExecutorService worker = Executors.newSingleThreadExecutor();
    try (Connection fence = jdbc.getDataSource().getConnection()) {
      fence.setAutoCommit(false);
      try (PreparedStatement lock = fence.prepareStatement("SELECT id FROM departments WHERE id=? FOR UPDATE")) {
        lock.setLong(1, rootId);
        try (ResultSet rows = lock.executeQuery()) {
          assertTrue(rows.next());
        }
      }
      observedLock.entered.set(reached);
      Future<ResponseEntity<String>> pending = worker.submit(
          () -> submit(admin, "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null));
      assertTrue(reached.await(15, TimeUnit.SECONDS));
      try (PreparedStatement revoke = fence.prepareStatement(
          "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?")) {
        revoke.setLong(1, adminRoleId);
        revoke.setLong(2, permissionIds.get("rbac.roles.constraints.create"));
        assertEquals(1, revoke.executeUpdate());
      }
      new ProtectedFixtureData(jdbc, protection).rolePermissions(fence, adminRoleId);
      fence.commit();
      assertError(pending.get(20, TimeUnit.SECONDS), 403, "PERMISSION_DENIED");
      assertEquals(0, count(admin));
    } finally {
      observedLock.entered.set(null);
      worker.shutdownNow();
    }
  }

  /** 新建规则返回稳定编号。 */
  private long rule(String admin, String relation, String type, List<Long> members,
      List<Long> required, Integer minimum, Integer maximum) throws Exception {
    return success(submit(admin, relation, type, members, required, minimum, maximum), 201)
        .path("id").asLong();
  }

  /** 使用真实的规则配置路由。 */
  private ResponseEntity<String> submit(String admin, String relation, String type,
      List<Long> members, List<Long> required, Integer minimum, Integer maximum) throws Exception {
    return request("POST", CONSTRAINTS, admin,
        definition(relation, type, members, required, minimum, maximum));
  }

  /** 核对中文建议和高亮成员，已满足的共现条件不能被误标为冲突。 */
  private void assertConflict(ResponseEntity<String> response, String relation, List<Long> ids,
      String... details) throws Exception {
    assertError(response, 409, "RBAC_CONSTRAINT_VIOLATION");
    JsonNode error = json.readTree(response.getBody());
    assertThat(error.path("message").asText()).contains(details).doesNotContain("员工 #", "角色 #");
    assertEquals(relation, error.at("/data/relation").asText());
    List<Long> highlights = new ArrayList<>();
    error.at("/data/conflictIds").forEach(id -> highlights.add(id.asLong()));
    assertThat(highlights).containsExactlyInAnyOrderElementsOf(ids);
  }

  /** 组装可复用的规则定义，省略未提供的上下限。 */
  private Map<String, Object> definition(String relation, String type, List<Long> members,
      List<Long> required, Integer minimum, Integer maximum) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("name", type + " 示例");
    result.put("relation", relation);
    result.put("type", type);
    result.put("memberIds", members);
    result.put("requiredIds", required);
    if (minimum != null) result.put("minimum", minimum);
    if (maximum != null) result.put("maximum", maximum);
    return result;
  }

  /** 便于在同一场景隔离不同类型的约束。 */
  private void removeRules(String admin) throws Exception {
    JsonNode items = success(request("GET", CONSTRAINTS, admin, null), 200).path("items");
    List<Long> ids = new ArrayList<>();
    items.forEach(item -> ids.add(item.path("id").asLong()));
    for (Long id : ids) {
      assertEquals(204, request("DELETE", CONSTRAINTS + "/" + id, admin, null)
          .getStatusCode().value());
    }
  }

  /** 规则数量、授权结果均经提交后的接口或数据库查询。 */
  private long count(String admin) throws Exception {
    return success(request("GET", CONSTRAINTS, admin, null), 200).path("total").asLong();
  }

  /** 解析独立于角色编号的员工编号，置于测试夹具边界。 */
  private long user(String username) {
    return jdbc.queryForObject("SELECT id FROM users WHERE username=?", Long.class, username);
  }

  /** 人员授予入口采用完整已选集合。 */
  private String userRoles(long id) {
    return USERS + "/" + id + "/roles";
  }

  /** 不经应用内状态缓存验证最终保存的直接角色。 */
  private List<Long> assigned(long employee) {
    return jdbc.queryForList(
        "SELECT role_id FROM user_roles WHERE user_id=? ORDER BY role_id", Long.class, employee);
  }

  /** 成功的员工授予使用真实管理请求。 */
  private void assignments(String admin, long employee, List<Long> ids) throws Exception {
    success(request("PUT", userRoles(employee), admin, Map.of("ids", ids)), 200);
  }

  /** 失败返回通用规则冲突且不改变已有关系。 */
  private void rejectedAssignments(String admin, long employee, List<Long> ids) throws Exception {
    List<Long> before = assigned(employee);
    assertError(request("PUT", userRoles(employee), admin, Map.of("ids", ids)),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(before, assigned(employee));
  }

  /** 检查角色权限替换使用实际 HTTP 事务。 */
  private void grant(String admin, long role, List<Long> ids) throws Exception {
    success(request("PUT", selected(role), admin, Map.of("ids", ids)), 200);
  }

  /** 分别核对 DTO 唯一性和三类处理器的参数约束，拒绝后不能留下规则。 */
  @Test
  @DisplayName("TC-R25 规则必须具备本类型参数，且不可混用其他类型的参数")
  void R25_rejectsMixedConstraintParameters() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r36-param-a", "规则甲");
    long second = create(admin, "r36-param-b", "规则乙");
    long third = create(admin, "r36-param-c", "规则丙");
    List<Long> pair = List.of(first, second);
    List<Long> other = List.of(third);
    for (Map<String, Object> invalid : List.of(
        definition("USER_ROLE", "CARDINALITY", pair, List.of(), null, null),
        definition("USER_ROLE", "CARDINALITY", pair, List.of(), null, 3),
        definition("USER_ROLE", "CARDINALITY", pair, other, null, 1),
        definition("USER_ROLE", "MUTEX", List.of(first), List.of(), null, null),
        definition("USER_ROLE", "MUTEX", pair, other, null, null),
        definition("USER_ROLE", "MUTEX", pair, List.of(), 0, null),
        definition("USER_ROLE", "MUTEX", pair, List.of(), null, 1),
        definition("USER_ROLE", "COREQUISITE", pair, List.of(), null, null),
        definition("USER_ROLE", "COREQUISITE", pair, List.of(first), null, null),
        definition("USER_ROLE", "COREQUISITE", pair, other, 1, null))) {
      assertError(request("POST", CONSTRAINTS, admin, invalid), 400, "INVALID_ARGUMENT");
    }
    Map<String, Object> body = definition("USER_ROLE", "CARDINALITY", pair, List.of(), null, 1);
    body.remove("memberIds");
    assertError(request("POST", CONSTRAINTS, admin, body), 400, "INVALID_ARGUMENT");
    assertEquals(0, count(admin));
    body.put("memberIds", pair);
    body.remove("requiredIds");
    account("r36-no-min", childId, List.of());
    assignments(admin, user("r36-no-min"), List.of(first));
    success(request("POST", CONSTRAINTS, admin, body), 201);
    rejectedAssignments(admin, user("r36-no-min"), pair);
  }

  /** 共同祖先只能计入一次，根部门内有路由授权的非管理员仍无权维护。 */
  @Test
  @DisplayName("TC-R25 菱形继承按唯一成员计数，维护约束另查五级资格")
  void R25_countsSharedAncestorOnce() throws Exception {
    String admin = token("t09-admin");
    long root = create(admin, "rule-root", "共同父角色");
    long left = create(admin, "rule-left", "左父角色");
    long right = create(admin, "rule-right", "右父角色");
    long leaf = create(admin, "rule-leaf", "直接角色");
    for (long parent : List.of(left, right)) {
      success(request("PUT", PARENTS.formatted(parent), admin, Map.of("ids", List.of(root))), 200);
    }
    success(request("PUT", PARENTS.formatted(leaf), admin, Map.of("ids", List.of(left, right))), 200);
    account("diamond", childId, List.of());
    assignments(admin, user("diamond"), List.of(leaf));
    long outsider = create(admin, "rule-other", "另一角色");
    long reader = account("root-reader", rootId, List.of(permissionIds.get("rbac.roles.constraints.create")));
    jdbc.update("UPDATE roles SET management_level=3 WHERE id=?", reader);
    List<Long> members = List.of(root, outsider);
    assertError(submit(token("root-reader"), "USER_ROLE", "CARDINALITY", members, List.of(), null, 1),
        403, "MANAGEMENT_SCOPE_DENIED");
    rule(admin, "USER_ROLE", "CARDINALITY", members, List.of(), null, 1);
    rejectedAssignments(admin, user("diamond"), List.of(leaf, outsider));
  }
}
