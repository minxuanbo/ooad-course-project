package com.municipal.rbaccore.infrastructure.reactive;

import com.municipal.rbaccore.infrastructure.logging.LayerLoggingAspect;
import com.municipal.rbaccore.infrastructure.persistence.protection.PersonnelProtection;
import com.municipal.rbaccore.service.fullpower.read.ReactiveIdentitySource;
import com.municipal.rbaccore.service.fullpower.domain.model.*;
import io.micrometer.core.instrument.MeterRegistry;
import io.r2dbc.spi.Row;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** 以 R2DBC SQL 恢复满血领域事实。数据库只取事实，领域对象执行授权计算。 */
@RequiredArgsConstructor
public final class R2dbcIdentitySource implements ReactiveIdentitySource {
  // 角色继承没有固定层数上限。外层查询临时扩展 MySQL CTE 深度，UNION 去重且 HTTP 截止时间仍生效。
  private static final String REACHABLE_ROLES = """
      WITH RECURSIVE reachable(role_id) AS (
        SELECT role_id FROM user_roles WHERE user_id=:id
        UNION DISTINCT
        SELECT parent_role_id FROM role_inheritance JOIN reachable USING (role_id)
      )
      """;
  private static final String APPLICATIONS = """
      FROM systems s LEFT JOIN application_profiles p ON p.system_id=s.id
      WHERE s.enabled=1 AND s.connection_status='CONNECTED'
      """;

  private final DatabaseClient database;
  private final TransactionalOperator transactions;
  private final PersonnelProtection protection;
  private final MeterRegistry meters;

  /** Mono 完成时才返回，取消或错误退出经事务管理器释放连接。 */
  @Override
  public <T> Mono<T> snapshot(Mono<T> read) {
    return LayerLoggingAspect.observe("R2dbcIdentitySource.snapshot",
        transactions.transactional(read).doOnCancel(() ->
            meters.counter("rbac.fullpower.reactive.transaction.cancellations").increment()));
  }

  /** 主体签名与直接成员签名均核对；可达父角色沿同一事务读取。 */
  @Override
  public Mono<AuthorizationFacts> facts(Long id) {
    return database.sql("""
        SELECT u.*, d.code AS dept_code, d.name AS dept_name, d.parent_id AS dept_parent,
               d.type AS dept_type, d.deleted AS dept_deleted
        FROM users u JOIN departments d ON d.id=u.department_id WHERE u.id=:id
        """).bind("id", id).map((row, metadata) -> account(row)).one()
        .flatMap(account -> assignedRoles(id).flatMap(assigned -> {
          protection.verifyMembership(
              account.rolesSignature(), "user-roles", account.user().username(), assigned.stream().toList());
          if (!account.user().enabled() || assigned.isEmpty()) {
            return Mono.just(new AuthorizationFacts(account.user()));
          }
          // 同一个连接串行消费结果，不在事务内并发提交 SQL。
          return roleRows(id, account.user().department().id()).collectList()
              .flatMap(rows -> permissions(id).collectList().flatMap(grants ->
                  ancestors(account.user().department().id()).collectList()
                      .map(ancestors -> restore(account.user(), assigned, rows, grants, Set.copyOf(ancestors)))));
        }));
  }

  /** 受管组织范围使用与同步路径相同的可信来源、节点状态和领域范围算法。 */
  @Override
  public Mono<OrganizationFacts> organization() {
    return database.sql("""
        SELECT department_id FROM import_sources
        WHERE source_type='ORGANIZATION' AND source_key='总公司' AND department_id IS NOT NULL
        """).map((row, metadata) -> row.get("department_id", Long.class)).one()
        .flatMap(root -> database.sql("""
            SELECT id,code,name,parent_id,type,deleted FROM departments WHERE deleted=0
            """).map((row, metadata) -> new Department(
                row.get("id", Long.class), row.get("code", String.class), row.get("name", String.class),
                row.get("parent_id", Long.class), Department.Type.valueOf(row.get("type", String.class)),
                enabled(row, "deleted")))
            .all().collectList().map(departments -> new OrganizationFacts(root, departments)));
  }

  /** 登录短码来自当前应用配置，保留未指定短码的应用。 */
  @Override
  public Mono<ExternalApplication> application(String code) {
    return database.sql("SELECT p.login_permission_code " + APPLICATIONS + " AND s.code=:code")
        .bind("code", code)
        .map((row, metadata) -> new ExternalApplication(row.get("login_permission_code", String.class))).one();
  }

  /** 动态 CORS 入口采用与同步 CORS 过滤器相同的已连接应用条件。 */
  Flux<String> activeEntryUrls() {
    return database.sql("SELECT p.entry_url " + APPLICATIONS + " AND p.entry_url IS NOT NULL")
        .map((row, metadata) -> row.get("entry_url", String.class)).all();
  }

  /** 版本触发器在原授权事务内更新。 */
  @Override
  public Mono<String> version() {
    return database.sql("SELECT version FROM authorization_cache_state WHERE id=1")
        .map((row, metadata) -> row.get("version", String.class)).one();
  }

  /** 保留账号签名中的明文字段及存储索引，任何不匹配均拒绝当前请求。 */
  private Account account(Row row) {
    String username = row.get("username", String.class);
    String name = protection.decrypt("personnel-name", row.get("name", String.class));
    String phone = protection.decrypt("personnel-phone", row.get("phone", String.class));
    String hash = row.get("password_hash", String.class);
    String position = row.get("position", String.class);
    Long departmentId = row.get("department_id", Long.class);
    boolean active = enabled(row, "enabled");
    protection.verify(
        row.get("info_signature", String.class), "user-info", username,
        Arrays.asList(hash, name, phone, row.get("phone_lookup", String.class), position,
            departmentId.toString(), active ? "1" : "0"));
    Department department = new Department(departmentId, row.get("dept_code", String.class),
        row.get("dept_name", String.class), row.get("dept_parent", Long.class),
        Department.Type.valueOf(row.get("dept_type", String.class)), enabled(row, "dept_deleted"));
    return new Account(new User(row.get("id", Long.class), username, hash, name, phone,
        position, department, active, Set.of()), row.get("roles_signature", String.class));
  }

  /** 独立取得真实的直接角色集合，并完整保留空集合。 */
  private Mono<Set<Long>> assignedRoles(Long id) {
    return database.sql("SELECT role_id FROM user_roles WHERE user_id=:id").bind("id", id)
        .map((row, metadata) -> row.get("role_id", Long.class)).all().collectList().map(Set::copyOf);
  }

  /** 同时读取角色状态、直接父边及本部门显式规则，保留停用和无权限角色。 */
  private Flux<RoleRow> roleRows(Long id, Long departmentId) {
    return database.sql(REACHABLE_ROLES + """
        SELECT /*+ SET_VAR(cte_max_recursion_depth=4294967295) */ r.id,r.code,r.name,r.management_level,r.enabled,r.role_type,r.permissions_signature,
               d.id AS owner_id,d.code AS owner_code,d.name AS owner_name,d.type AS owner_type,
               d.parent_id AS owner_parent,d.deleted AS owner_deleted, cfg.allowed,
               edge.parent_role_id, s.id AS app_id,s.code AS app_code,s.name AS app_name,
               s.enabled AS app_enabled,s.connection_status AS app_status
        FROM reachable rr JOIN roles r ON r.id=rr.role_id
        LEFT JOIN role_inheritance edge ON edge.role_id=r.id
        LEFT JOIN departments d ON d.id=r.owner_department_id
        LEFT JOIN systems s ON s.id=r.application_id
        LEFT JOIN role_department_rules cfg ON cfg.role_id=r.id AND cfg.department_id=:departmentId
        """).bind("id", id).bind("departmentId", departmentId).map((row, metadata) -> {
          Long owner = row.get("owner_id", Long.class);
          Department ownerDepartment = owner == null ? null : new Department(owner,
              row.get("owner_code", String.class), row.get("owner_name", String.class),
              row.get("owner_parent", Long.class),
              Department.Type.valueOf(row.get("owner_type", String.class)), enabled(row, "owner_deleted"));
          return new RoleRow(row.get("id", Long.class), row.get("code", String.class),
              row.get("name", String.class), row.get("management_level", Integer.class),
              enabled(row, "enabled"), Role.Type.valueOf(row.get("role_type", String.class)),
              row.get("permissions_signature", String.class), ownerDepartment, system(row, "app"),
              row.get("allowed", Boolean.class), row.get("parent_role_id", Long.class));
        }).all();
  }

  /** 查出每个实际成员权限和全部关联 API，即便资源停用或不在同一应用。 */
  private Flux<PermissionRow> permissions(Long id) {
    return database.sql(REACHABLE_ROLES + """
        SELECT /*+ SET_VAR(cte_max_recursion_depth=4294967295) */ rp.role_id,p.id,p.code,p.name,p.parent_id,p.type,p.enabled,
               ps.id AS perm_id,ps.code AS perm_code,ps.name AS perm_name,
               ps.enabled AS perm_enabled,ps.connection_status AS perm_status,
               api.id AS resource_id,api.http_method,api.path_template,api.enabled AS resource_enabled,
               ars.id AS api_id,ars.code AS api_code,ars.name AS api_name,
               ars.enabled AS api_enabled,ars.connection_status AS api_status
        FROM reachable rr JOIN role_permissions rp ON rp.role_id=rr.role_id
        JOIN permissions p ON p.id=rp.permission_id JOIN systems ps ON ps.id=p.system_id
        LEFT JOIN permission_apis pa ON pa.permission_id=p.id
        LEFT JOIN api_resources api ON api.id=pa.api_id LEFT JOIN systems ars ON ars.id=api.system_id
        """).bind("id", id).map((row, metadata) -> {
          Long apiId = row.get("resource_id", Long.class);
          ApiResource resource = apiId == null ? null : new ApiResource(apiId, system(row, "api"),
              new ApiResource.Route(row.get("http_method", String.class), row.get("path_template", String.class)),
              enabled(row, "resource_enabled"));
          return new PermissionRow(row.get("role_id", Long.class), row.get("id", Long.class),
              row.get("code", String.class), row.get("name", String.class), row.get("parent_id", Long.class),
              Permission.Type.valueOf(row.get("type", String.class)), enabled(row, "enabled"),
              system(row, "perm"), resource);
        }).all();
  }

  /** 按当前有效祖先还原历史部门角色适用证据，循环关系去重。 */
  private Flux<Long> ancestors(Long id) {
    return database.sql("""
        WITH RECURSIVE ancestors AS (
          SELECT id,parent_id FROM departments WHERE id=:id AND deleted=0
          UNION DISTINCT
          SELECT d.id,d.parent_id FROM departments d JOIN ancestors a ON d.id=a.parent_id WHERE d.deleted=0
        ) SELECT id FROM ancestors
        """).bind("id", id).map((row, metadata) -> row.get("id", Long.class)).all();
  }

  /** 聚合联结行并验证完整直接集合，再交给满血版角色和权限模型。 */
  private AuthorizationFacts restore(User user, Set<Long> assigned, List<RoleRow> rows,
      List<PermissionRow> grants, Set<Long> ancestors) {
    Map<Long, Set<ApiResource>> apis = new HashMap<>();
    for (PermissionRow grant : grants) {
      if (grant.api() != null) {
        apis.computeIfAbsent(grant.id(), ignored -> new HashSet<>()).add(grant.api());
      }
    }
    Map<Long, Permission> allPermissions = new HashMap<>();
    Map<Long, Set<Permission>> direct = new HashMap<>();
    for (PermissionRow grant : grants) {
      Permission actual = allPermissions.computeIfAbsent(grant.id(), ignored -> Permission.restore(
          grant.id(), grant.system(), grant.parent(), grant.code(), grant.name(), grant.type(),
          grant.enabled(), apis.getOrDefault(grant.id(), Set.of())));
      direct.computeIfAbsent(grant.role(), ignored -> new HashSet<>()).add(actual);
    }
    Map<Long, Role> roles = new HashMap<>();
    Map<Long, Set<Long>> parents = new HashMap<>();
    for (RoleRow row : rows) {
      roles.computeIfAbsent(row.id(), ignored -> role(row, user, direct.getOrDefault(row.id(), Set.of())));
      if (row.parent() != null) {
        parents.computeIfAbsent(row.id(), ignored -> new HashSet<>()).add(row.parent());
      }
    }
    Set<Role> assignedRoles = new HashSet<>();
    for (Long id : assigned) assignedRoles.add(roles.get(id));
    User restored = new User(user.id(), user.username(), user.passwordHash(), user.name(),
        user.phone(), user.position(), user.department(), user.enabled(), assignedRoles);
    return new AuthorizationFacts(restored, ancestors, new RoleHierarchy(roles, parents));
  }

  /** 即使角色空集或已停用，直接权限签名也必须与原表一致。 */
  private Role role(RoleRow row, User user, Set<Permission> direct) {
    protection.verifyMembership(row.signature(), "role-permissions", row.code(),
        direct.stream().map(Permission::id).toList());
    Map<Long, Boolean> rules =
        row.allowed() == null ? Map.of() : Map.of(user.department().id(), row.allowed());
    return new Role(row.id(), row.code(), row.name(), row.level(), row.enabled(), direct,
        row.type(), row.owner(), row.application(), rules);
  }

  /** 同一授权行中可能同时携带权限及 API 所属应用。 */
  private ApplicationSystem system(Row row, String prefix) {
    Long id = row.get(prefix + "_id", Long.class);
    return id == null ? null : new ApplicationSystem(id, row.get(prefix + "_code", String.class),
        row.get(prefix + "_name", String.class), enabled(row, prefix + "_enabled"),
        ApplicationSystem.Connection.valueOf(row.get(prefix + "_status", String.class)));
  }

  /** MySQL BIT 列通过驱动的布尔映射读取。 */
  private boolean enabled(Row row, String name) {
    return Boolean.TRUE.equals(row.get(name, Boolean.class));
  }

  /** 验签完成后保留加载角色所需的主体。 */
  private record Account(User user, String rolesSignature) {}

  /** 角色事实、当前部门规则及单条父边。 */
  private record RoleRow(Long id, String code, String name, Integer level, boolean enabled,
      Role.Type type, String signature, Department owner, ApplicationSystem application,
      Boolean allowed, Long parent) {}

  /** 权限本体及一条可选的 API 关联。 */
  private record PermissionRow(Long role, Long id, String code, String name, Long parent,
      Permission.Type type, boolean enabled, ApplicationSystem system, ApiResource api) {}
}
