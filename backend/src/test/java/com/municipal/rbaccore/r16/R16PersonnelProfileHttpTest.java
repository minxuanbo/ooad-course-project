package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 通过人员管理入口验证资料编辑、登录标识变更和授权保护。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "spring.jpa.properties.hibernate.generate_statistics=true",
      "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
    })
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R16PersonnelProfileHttpTest extends PersonnelManagementHttpFixture {
  private static final String PROFILE = USERS + "/{id}/profile";
  private static final String SEARCH = USERS + "?q=";
  private static final String EDIT = "rbac.users.profile.write";
  private static final String OLD_PHONE = "13947000001";
  private static final String PHONE = "13947000002";
  private static final String NAME = "资料测试员";
  private static final String POSITION = "工程质检员";

  /** 修改已有员工资料后，新的登录标识仍指向同一账号，目录和审计分别遵守披露边界。 */
  @Test
  @DisplayName("TC-R16 修改姓名、电话和岗位，保留身份与授权，旧号不可再用")
  void R16_changesProfileWithoutChangingIdentityOrAccess() throws Exception {
    String admin = token(ROOT);
    fixtureData().phone(deptUserId, OLD_PHONE);
    assertEquals(deptUserId, success(login(OLD_PHONE), 200).path("user").path("id").asLong());
    Map<String, Object> before = row(deptUserId);
    ResponseEntity<String> saved =
        put(deptUserId, admin, profile(" " + NAME + " ", " " + PHONE + " ", " " + POSITION + " "));
    assertSaved(saved);
    Document event = auditOne(saved.getHeaders().getFirst("X-Request-Id"));
    assertEquals(204, event.getInteger("http_status"));
    assertEquals(PROFILE, event.getString("request_path"));
    assertEquals("AUTHORIZATION", event.getString("event_type"));
    assertEquals(ROOT, event.getString("username"));
    for (String value : List.of(NAME, PHONE, OLD_PHONE, POSITION, admin)) {
      assertFalse(event.toJson().contains(value));
    }

    Map<String, Object> after = row(deptUserId);
    for (String field :
        List.of("id", "username", "department_id", "password_hash", "enabled", "roles_signature")) {
      assertEquals(before.get(field), after.get(field), field);
    }
    assertEquals(List.of(personnelRoleId), savedRoleIds(deptUserId));
    assertNotEquals(before.get("info_signature"), after.get("info_signature"));
    assertNotEquals(NAME, after.get("name"));
    assertNotEquals(PHONE, after.get("phone"));
    assertEquals(protection.phoneIndex(PHONE), after.get("phone_lookup"));

    JsonNode items = success(request("GET", SEARCH + DEPT, admin, null), 200).path("items");
    assertEquals(1, items.size());
    JsonNode listed = items.get(0);
    assertStoredUser(listed, deptUserId);
    assertEquals(NAME, listed.path("name").asText());
    assertEquals(PHONE, listed.path("phone").asText());
    assertEquals(POSITION, listed.path("position").asText());

    assertError(login(OLD_PHONE), 401, "LOGIN_FAILED");
    JsonNode byPhone = success(login(PHONE), 200).path("user");
    assertEquals(NAME, byPhone.path("name").asText());
    assertEquals(deptUserId, byPhone.path("id").asLong());
    assertEquals(byPhone, success(login(DEPT), 200).path("user"));
  }

  /** 同一个人的工号和手机号可以相等，去掉手机号后仍可通过工号登录。 */
  @Test
  @DisplayName("TC-R16 可保留本人的手机号或使用本人工号，空白及 null 清除可选字段")
  void R16_keepsOwnIdentifiersAndClearsOptionalValues() throws Exception {
    String admin = token(ROOT);
    fixtureData().phone(root2UserId, PHONE);
    assertSaved(put(root2UserId, admin, profile(NAME, PHONE, POSITION)));
    assertEquals(protection.phoneIndex(PHONE), row(root2UserId).get("phone_lookup"));
    assertSaved(put(root2UserId, admin, profile(NAME, ROOT2, POSITION)));
    assertEquals(root2UserId, success(login(ROOT2), 200).path("user").path("id").asLong());

    for (Map<String, Object> cleared :
        List.of(profile(NAME, "   ", "   "), profile(NAME, null, null))) {
      assertSaved(put(root2UserId, admin, profile(NAME, PHONE, POSITION)));
      assertSaved(put(root2UserId, admin, cleared));
      Map<String, Object> stored = row(root2UserId);
      assertNull(stored.get("phone"));
      assertNull(stored.get("phone_lookup"));
      assertNull(stored.get("position"));
      assertError(login(PHONE), 401, "LOGIN_FAILED");
      assertEquals(root2UserId, success(login(ROOT2), 200).path("user").path("id").asLong());
    }
  }

  /** 编辑不赋予管理端登录资格，也不恢复已经停用的账号。 */
  @Test
  @DisplayName("TC-R16 编辑后无角色员工仍无登录资格，已停用员工仍不能登录")
  void R16_preservesAdmissionRestrictions() throws Exception {
    String admin = token(ROOT);
    assertSaved(put(employeeUserId, admin, profile(NAME, PHONE, POSITION)));
    assertError(login(PHONE), 403, "MANAGEMENT_ACCESS_DENIED");
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
    success(request("PATCH", status(deptUserId), admin, Map.of("enabled", false)), 200);
    assertSaved(put(deptUserId, admin, profile(NAME, OLD_PHONE, POSITION)));
    assertEquals(false, row(deptUserId).get("enabled"));
    assertError(login(OLD_PHONE), 401, "LOGIN_FAILED");
  }

  /** 与其他人的任一登录入口冲突时，必须同时保留原资料、索引和签名。 */
  @Test
  @DisplayName("TC-R16 与其他账号的手机号或工号冲突均返回 409，整份资料保持不变")
  void R16_rejectsCrossAccountCollisions() throws Exception {
    String admin = token(ROOT);
    fixtureData().phone(deptUserId, OLD_PHONE);
    fixtureData().phone(siblingUserId, PHONE);
    Map<String, Object> original = row(deptUserId);
    for (String conflict : List.of(" " + PHONE + " ", ROOT2, Character.toString(1) + ROOT2)) {
      assertError(put(deptUserId, admin, profile(NAME, conflict, POSITION)), 409, "DATA_CONFLICT");
      assertEquals(original, row(deptUserId));
    }
    assertEquals(deptUserId, success(login(OLD_PHONE), 200).path("user").path("id").asLong());
  }

  /** 两个目标竞争同一个手机号，只有赢家可以改变任何资料。 */
  @Test
  @DisplayName("TC-R16 并发抢占手机号只提交一次，另一份修改整体拒绝")
  void R16_serializesTelephoneClaims() throws Exception {
    String admin = token(ROOT);
    Map<String, Object> proposal = profile(NAME, PHONE, POSITION);
    Map<String, Object> first = row(employeeUserId);
    Map<String, Object> second = row(siblingUserId);
    assertEquals(
        List.of(204, 409),
        concurrently(
            () -> put(employeeUserId, admin, proposal), () -> put(siblingUserId, admin, proposal)));
    long winner =
        jdbc.queryForObject(
            "SELECT id FROM users WHERE phone_lookup=?", Long.class, protection.phoneIndex(PHONE));
    assertTrue(winner == employeeUserId || winner == siblingUserId);
    assertEquals(POSITION, row(winner).get("position"));
    if (winner == employeeUserId) {
      assertEquals(second, row(siblingUserId));
    } else {
      assertEquals(first, row(employeeUserId));
    }
  }

  /** 资料必须显式给出三个字段，且不允许附带权限、归属或口令变更。 */
  @Test
  @DisplayName("TC-R16 接受长度上界，拒绝缺项、空姓名、超长、错误类型和越权字段")
  void R16_validatesEntireProfileBeforeSaving() throws Exception {
    String admin = token(ROOT);
    String longestName = "名".repeat(100);
    String longestPhone = "1".repeat(32);
    String longestPosition = "岗".repeat(191);
    assertSaved(put(employeeUserId, admin, profile(longestName, longestPhone, longestPosition)));
    Map<String, Object> original = row(employeeUserId);
    assertEquals(longestName, protection.decrypt("personnel-name", (String) original.get("name")));
    assertEquals(
        longestPhone, protection.decrypt("personnel-phone", (String) original.get("phone")));
    assertEquals(longestPosition, original.get("position"));
    for (String key : List.of("name", "phone", "position")) {
      Map<String, Object> payload = profile(NAME, PHONE, POSITION);
      payload.remove(key);
      assertError(put(employeeUserId, admin, payload), 400, "INVALID_ARGUMENT");
      payload.put(key, 123);
      assertError(put(employeeUserId, admin, payload), 400, "INVALID_ARGUMENT");
    }
    for (Map<String, Object> invalid :
        List.of(
            profile(null, PHONE, POSITION),
            profile("   ", PHONE, POSITION),
            profile(longestName + "名", PHONE, POSITION),
            profile(NAME, longestPhone + "1", POSITION),
            profile(NAME, PHONE, longestPosition + "岗"))) {
      assertError(put(employeeUserId, admin, invalid), 400, "INVALID_ARGUMENT");
    }
    for (String extra : List.of("username", "password", "departmentId", "enabled", "roleIds")) {
      Map<String, Object> payload = profile(NAME, PHONE, POSITION);
      payload.put(extra, "forbidden");
      assertError(put(employeeUserId, admin, payload), 400, "INVALID_ARGUMENT");
    }
    assertEquals(original, row(employeeUserId));
    assertTrue(savedRoleIds(employeeUserId).isEmpty());
  }

  /** 读目录或持有其他写接口均不代表可编辑。预检先保护范围，不能借不存在的编号探测。 */
  @Test
  @DisplayName("TC-R16 编辑要求独立授权，限制本人、同级、上级和范围外人员")
  void R16_requiresCapabilityAndManageableTarget() throws Exception {
    Map<String, Object> body = profile(NAME, PHONE, POSITION);
    assertError(put(employeeUserId, null, body), 401, "AUTHENTICATION_REQUIRED");
    assertError(put(employeeUserId, token(DEPT), body), 403, "PERMISSION_DENIED");
    long roleId = role("r47-editor", List.of(permissionIds.get(EDIT)), true);
    long editor = account("r47-editor", childId, List.of(roleId));
    String scoped = token("r47-editor");
    for (long id : List.of(editor, childAdminUserId, deptUserId, siblingUserId, 999999999L)) {
      assertError(put(id, scoped, body), 403, "MANAGEMENT_SCOPE_DENIED");
    }
    assertError(put(siblingUserId, scoped, Map.of()), 403, "MANAGEMENT_SCOPE_DENIED");
    assertError(put(999999999L, token(ROOT), body), 404, "RESOURCE_NOT_FOUND");
    assertSaved(put(employeeUserId, scoped, body));
    assertEquals(POSITION, row(employeeUserId).get("position"));
  }

  /** 请求已通过门禁并等待根锁，此时撤回权限，旧令牌不得继续写入。 */
  @Test
  @DisplayName("TC-R16 等待根锁时撤销编辑授权，锁后重验拒绝原请求")
  void R16_rechecksRevokedGrantAfterLock() throws Exception {
    long roleId = role("r47-delayed", List.of(permissionIds.get(EDIT)), true);
    account("r47-delayed", childId, List.of(roleId));
    String scoped = token("r47-delayed");
    Map<String, Object> original = row(employeeUserId);
    CountDownLatch entered = new CountDownLatch(1);
    observedLock.entered.set(entered);
    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      Future<ResponseEntity<String>> pending =
          new TransactionTemplate(transactions)
              .execute(
                  transaction -> {
                    departments.lockById(rootId).orElseThrow();
                    Future<ResponseEntity<String>> request =
                        executor.submit(
                            () -> put(employeeUserId, scoped, profile(NAME, PHONE, POSITION)));
                    try {
                      assertTrue(entered.await(10, TimeUnit.SECONDS));
                    } catch (InterruptedException exception) {
                      Thread.currentThread().interrupt();
                      throw new IllegalStateException(exception);
                    }
                    assertEquals(
                        1,
                        jdbc.update(
                            "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
                            roleId,
                            permissionIds.get(EDIT)));
                    fixtureData().rolePermissions(roleId);
                    return request;
                  });
      assertError(pending.get(15, TimeUnit.SECONDS), 403, "PERMISSION_DENIED");
      assertEquals(original, row(employeeUserId));
    } finally {
      observedLock.entered.set(null);
    }
  }

  /** PUT 的空值代表有意清除，和缺少键严格区分。 */
  private Map<String, Object> profile(String name, String phone, String position) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("name", name);
    fields.put("phone", phone);
    fields.put("position", position);
    return fields;
  }

  /** 只使用被编辑人员编号，部门范围始终由服务端读取。 */
  private ResponseEntity<String> put(long id, String bearer, Map<String, Object> fields)
      throws Exception {
    return request("PUT", PROFILE.replace("{id}", Long.toString(id)), bearer, fields);
  }

  /** 204 不得回显姓名、手机号等资料，也不得套用常规的 JSON 外壳。 */
  private void assertSaved(ResponseEntity<String> response) {
    assertEquals(204, response.getStatusCode().value(), response::getBody);
    assertFalse(response.hasBody());
  }

  /** 使用已提交的数据库快照核对加密、签名以及失败时的原子性。 */
  private Map<String, Object> row(long id) {
    return jdbc.queryForMap("SELECT * FROM users WHERE id=?", id);
  }
}
