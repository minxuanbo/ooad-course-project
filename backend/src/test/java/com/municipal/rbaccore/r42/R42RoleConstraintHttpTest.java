package com.municipal.rbaccore.r42;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRule;
import com.municipal.rbaccore.service.ddd.domain.model.constraint.ConstraintRuleType;
import com.municipal.rbaccore.service.port.role.RoleConstraintUseCase;
import com.municipal.rbaccore.service.structured.constraint.StructuredConstraintType;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import com.municipal.rbaccore.shared.ProtectedFixtureData;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** 从真实 HTTP 和 MySQL 核对两类角色约束及原子保存。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import({RoleManagementHttpFixture.LockFixtures.class, R42RoleConstraintHttpTest.ExtraType.class})
class R42RoleConstraintHttpTest extends RoleManagementHttpFixture {
  private static final String PARENTS = ROLES + "/%d/parents";
  private static final String CONSTRAINTS = "/api/role-constraints";

  /** 保存一项最小规则后从同一入口回读数据库事实。 */
  @Test
  @DisplayName("TC-R42-A 配置并回读用户角色互斥规则")
  void R42_ConfiguresUserRoleExclusion() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-first", "职责甲");
    long second = create(admin, "r42-second", "职责乙");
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
    JsonNode beyond = success(
        request("GET", CONSTRAINTS + "?page=2147483647&size=100", admin, null), 200);
    assertEquals(0, beyond.path("items").size());
    assertEquals(1, beyond.path("total").asLong());
  }

  /** 对同一员工核对基数、互斥、共现的成功边界及失败后保留原集合。 */
  @Test
  @DisplayName("TC-R42-B 用户角色关系覆盖三种规则及批量授权回滚")
  void R42_UserRolesEnforceAllTypes() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-role-a", "职责甲");
    long second = create(admin, "r42-role-b", "职责乙");
    long third = create(admin, "r42-role-c", "职责丙");
    long base = account("r42-employee", childId, List.of());
    long employee = user("r42-employee");
    rule(admin, "USER_ROLE", "CARDINALITY", List.of(first, second, third), List.of(), 2, 2);
    String assignment = userRoles(employee);
    assertError(
        request(
            "PUT", assignment, admin,
            Map.of("ids", List.of(base, first), "expectedIds", List.of(base))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(List.of(base), assigned(employee));
    success(
        request(
            "PUT", assignment, admin,
            Map.of("ids", List.of(base, first, second), "expectedIds", List.of(base))),
        200);
    rejectedAssignments(admin, employee, List.of(base, first, second, third));
    assertEquals(List.of(first, second, base), assigned(employee));
    assignments(admin, employee, List.of(base));
    removeRules(admin);

    rule(admin, "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null);
    assignments(admin, employee, List.of(base, first));
    rejectedAssignments(admin, employee, List.of(base, first, second));
    assertEquals(List.of(first, base), assigned(employee));
    removeRules(admin);
    assignments(admin, employee, List.of(base));

    rule(admin, "USER_ROLE", "COREQUISITE", List.of(first), List.of(second, third), null, null);
    rejectedAssignments(admin, employee, List.of(base, first, second));
    assignments(admin, employee, List.of(base, first, second, third));
    rejectedAssignments(admin, employee, List.of(base, first, third));
    assignments(admin, employee, List.of(base, second));
  }

  /** 共现是有方向的依赖，移除必需角色后若仍持有触发角色，整组撤销必须回滚。 */
  @Test
  @DisplayName("TC-R42-P 用户持有角色 A 必须同时持有 B，单独持有 B 合法")
  void R42_userRequiresCompanionRoleInOneDirection() throws Exception {
    String admin = token("t09-admin");
    long trigger = create(admin, "r42-trigger", "触发角色");
    long required = create(admin, "r42-required", "必需角色");
    long base = account("r42-holder-user", childId, List.of());
    long employee = user("r42-holder-user");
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
  @DisplayName("TC-R42-Q 角色拥有权限 A 必须同时拥有 B，单独拥有 B 合法")
  void R42_roleRequiresCompanionPermissionInOneDirection() throws Exception {
    String admin = token("t09-admin");
    long trigger = alternativePermission("r42-trigger", "rbac.users.read");
    long required = alternativePermission("r42-required", "rbac.users.read");
    long role = create(admin, "r42-holder", "受限角色");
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
  @DisplayName("TC-R42-C 角色权限关系覆盖三种规则、父链和回滚")
  void R42_RolePermissionsEnforceAllTypes() throws Exception {
    String admin = token("t09-admin");
    long first = alternativePermission("r42-permission-a", "rbac.users.read");
    long second = alternativePermission("r42-permission-b", "rbac.users.read");
    long third = alternativePermission("r42-permission-c", "rbac.users.read");
    long child = create(admin, "r42-child", "继承角色");
    long parent = create(admin, "r42-parent", "父角色");
    grant(admin, parent, List.of(second));
    rule(admin, "ROLE_PERMISSION", "CARDINALITY", List.of(first, second, third), List.of(), 1, 2);
    success(request("PUT", PARENTS.formatted(child), admin, Map.of("ids", List.of(parent))), 200);
    grant(admin, child, List.of(first));
    assertError(request("PUT", selected(child), admin, Map.of("ids", List.of(first, third))),
        409, "RBAC_CONSTRAINT_VIOLATION");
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
  @DisplayName("TC-R42-D 用户角色闭包包含配置父链及停用成员")
  void R42_RejectsLatentInheritanceConflict() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-inherited-role", "直接职责");
    long second = create(admin, "r42-disabled-parent", "停用父角色");
    long base = account("r42-assigned", childId, List.of());
    long employee = user("r42-assigned");
    assignments(admin, employee, List.of(base, first));
    success(request("PATCH", role(second), admin, Map.of("enabled", false)), 200);
    rule(admin, "USER_ROLE", "MUTEX", List.of(first, second), List.of(), null, null);
    assertError(request("PUT", PARENTS.formatted(first), admin, Map.of("ids", List.of(second))),
        409, "RBAC_CONSTRAINT_VIOLATION");
    assertEquals(0, success(request("GET", PARENTS.formatted(first), admin, null), 200)
        .path("parents").size());
    assertEquals(List.of(first, base), assigned(employee));
  }

  /** 根锁让新增规则与冲突授权只能提交其中一项。 */
  @Test
  @DisplayName("TC-R42-E 规则配置与授权并发只有一种合法提交结果")
  void R42_SerializesRuleAndAssignment() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-race-a", "并发甲");
    long second = create(admin, "r42-race-b", "并发乙");
    long base = account("r42-race", childId, List.of());
    long employee = user("r42-race");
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
  @DisplayName("TC-R42-F 权限和输入边界、更新回滚、撤销后重试")
  void R42_ValidatesManagementAndKeepsOldRule() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-update-first", "一");
    long second = create(admin, "r42-update-second", "二");
    long third = create(admin, "r42-update-third", "三");
    long base = account("r42-target", childId, List.of());
    long employee = user("r42-target");
    account("r42-mapped-but-out-of-scope", childId,
        List.of(permissionIds.get("rbac.roles.constraints.read"),
            permissionIds.get("rbac.roles.constraints.create")));
    assertEquals(401, request("GET", CONSTRAINTS, null, null).getStatusCode().value());
    assertEquals(403, request("GET", CONSTRAINTS,
        token("r42-mapped-but-out-of-scope"), null).getStatusCode().value());
    assertEquals(403, rawRequest("POST", CONSTRAINTS,
        token("r42-mapped-but-out-of-scope"), "{").getStatusCode().value());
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
  @DisplayName("TC-R42-G 独立注册第四种规则即可校验真实授权")
  void R42_RegistersANewRuleType() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-plugin-a", "扩展职责甲");
    long second = create(admin, "r42-plugin-b", "扩展职责乙");
    long base = account("r42-plugin-user", childId, List.of());
    long employee = user("r42-plugin-user");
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
  @DisplayName("TC-R42-K 用户角色继承对基数去重与共现回滚")
  void R42_UserRoleInheritanceCountsEachRoleOnce() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-deduplicated", "共同来源");
    long second = create(admin, "r42-dependency", "必需职责");
    long holder = create(admin, "r42-holder", "持有职责");
    long base = account("r42-parent-user", childId, List.of());
    long employee = user("r42-parent-user");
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
  @DisplayName("TC-R42-L 角色权限批量配置与新增规则串行")
  void R42_SerializesRolePermissionsAndRules() throws Exception {
    String admin = token("t09-admin");
    long first = alternativePermission("r42-race-p-a", "rbac.users.read");
    long second = alternativePermission("r42-race-p-b", "rbac.users.read");
    long target = create(admin, "r42-race-permissions", "并发权限角色");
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
  @DisplayName("TC-R42-M 等待根锁时撤销规则新增权限")
  void R42_RechecksRulePermissionAfterLock() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-revoked-a", "职责一");
    long second = create(admin, "r42-revoked-b", "职责二");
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

  /** 新类型只需要提供对应策略的实现和注册方式。 */
  @TestConfiguration(proxyBeanMethods = false)
  static class ExtraType {
    /** Structured 使用脚本处理器注册额外规则。 */
    @Bean
    StructuredConstraintType structuredOdd() {
      return new StructuredConstraintType() {
        /** 新类型可由目录发现。 */
        @Override
        public RoleConstraintUseCase.Type type() {
          return new RoleConstraintUseCase.Type("PICK_ODD", "奇数组合", true, false);
        }

        /** 测试扩展只接受成员集合。 */
        @Override
        public boolean accepts(RoleConstraintUseCase.Definition rule) {
          return rule.requiredIds().isEmpty();
        }

        /** 零项不参与，参与主体只能持有奇数个。 */
        @Override
        public boolean permits(RoleConstraintUseCase.Definition rule, Set<Long> members) {
          return oddOrAbsent(rule.memberIds(), members, rule.minimum() != null);
        }
      };
    }

    /** DDD 运行时注册独立的领域规则。 */
    @Bean
    ConstraintRuleType dddOdd() {
      return new ConstraintRuleType() {
        /** 新注册规则有独立的稳定编码。 */
        @Override
        public Description description() {
          return new Description("PICK_ODD", "奇数组合", true, false);
        }

        /** 测试扩展只接受成员集合。 */
        @Override
        public boolean accepts(ConstraintRule rule) {
          return rule.requiredIds().isEmpty();
        }

        /** 由领域配置闭包提供成员集合。 */
        @Override
        public boolean permits(ConstraintRule rule, Set<Long> members) {
          return oddOrAbsent(rule.memberIds(), members, rule.minimum() != null);
        }
      };
    }

    /** 满血策略另外注册其领域类型，由规则实例在提交前调用。 */
    @Bean
    com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType fullpowerOdd() {
      return new com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRuleType() {
        /** 保留相同公共标识，测试只比较结果。 */
        @Override
        public Description description() {
          return new Description("PICK_ODD", "奇数组合", true, false);
        }

        /** 只接受不带必需集合的定义。 */
        @Override
        public boolean accepts(
            com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule rule) {
          return rule.requiredIds().isEmpty();
        }

        /** 从当前静态配置闭包判断参与者成员数量。 */
        @Override
        public boolean permits(
            com.municipal.rbaccore.service.fullpower.domain.model.constraint.ConstraintRule rule,
            Set<Long> members) {
          return oddOrAbsent(rule.memberIds(), members, rule.minimum() != null);
        }
      };
    }

    /** 测试夹具共享扩展期望，生产处理器仍各自实现。 */
    private boolean oddOrAbsent(List<Long> group, Set<Long> members, boolean nonempty) {
      long size = group.stream().filter(members::contains).count();
      return (!nonempty && size == 0) || size % 2 == 1;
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
  @DisplayName("TC-R42 规则必须具备本类型参数，且不可混用其他类型的参数")
  void R42_rejectsMixedConstraintParameters() throws Exception {
    String admin = token("t09-admin");
    long first = create(admin, "r42-param-a", "规则甲");
    long second = create(admin, "r42-param-b", "规则乙");
    long third = create(admin, "r42-param-c", "规则丙");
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
    account("r42-no-min", childId, List.of());
    assignments(admin, user("r42-no-min"), List.of(first));
    success(request("POST", CONSTRAINTS, admin, body), 201);
    rejectedAssignments(admin, user("r42-no-min"), pair);
  }

  /** 共同祖先只能计入一次，根部门内有路由授权的非管理员仍无权维护。 */
  @Test
  @DisplayName("TC-R42 菱形继承按唯一成员计数，维护约束另查五级资格")
  void R42_countsSharedAncestorOnce() throws Exception {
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
