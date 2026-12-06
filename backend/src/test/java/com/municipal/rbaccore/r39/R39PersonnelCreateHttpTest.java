package com.municipal.rbaccore.r39;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** R39：人员管理新增员工，校验写资格、部门范围、标识唯一性与口令脱敏。 */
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
class R39PersonnelCreateHttpTest extends PersonnelManagementHttpFixture {
  private static final String NEW_PASSWORD = "r39-initial-password";

  /** 有权者在管理子树内新增员工，回读字段且口令只保存哈希。 */
  @Test
  @DisplayName("TC-R39 新增员工保存字段、口令哈希与空角色集合")
  void R39_CreatesEmployeeWithHashedPassword() throws Exception {
    String admin = token(ROOT);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", " r39-new-user ");
    payload.put("name", " 新增员工 ");
    payload.put("departmentId", childId);
    payload.put("password", NEW_PASSWORD);
    payload.put("phone", "13800000000");
    payload.put("position", "道路质检员");
    JsonNode created = success(request("POST", USERS, admin, payload), 201);
    long id = created.get("id").asLong();
    assertEquals("r39-new-user", created.get("username").asText());
    assertEquals("新增员工", created.get("name").asText());
    assertEquals(childId, created.get("departmentId").asLong());
    assertTrue(created.get("enabled").asBoolean());
    assertEquals(0, created.get("roleIds").size());
    // 响应不返回口令或手机号，只保留最小人员字段。
    assertFalse(created.has("password"));
    assertFalse(created.has("phone"));
    Map<String, Object> stored =
        jdbc.queryForMap(
            "SELECT username,name,department_id,phone,position,password_hash FROM users WHERE id=?",
            id);
    assertEquals("r39-new-user", stored.get("username"));
    assertEquals("新增员工", stored.get("name"));
    assertEquals(childId, ((Number) stored.get("department_id")).longValue());
    assertEquals("13800000000", stored.get("phone"));
    assertEquals("道路质检员", stored.get("position"));
    String hash = (String) stored.get("password_hash");
    assertNotEquals(NEW_PASSWORD, hash);
    // BCrypt 产出以 $2a$/$2b$/$2y$ 开头的独立盐哈希。
    assertTrue(hash.startsWith("$2"));
  }

  /** 缺少新增权限的操作者被门禁拒绝，不产生任何记录。 */
  @Test
  @DisplayName("TC-R39 缺少新增员工实际API直接拒绝")
  void R39_RequiresCreatePermission() throws Exception {
    long before = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    assertError(
        request("POST", USERS, token(DEPT), createPayload("r39-no-perm", childId)),
        403,
        "PERMISSION_DENIED");
    assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
  }

  /** 拥有新增权限但目标部门不在管理子树内时按范围拒绝。 */
  @Test
  @DisplayName("TC-R39 越界部门与未知部门分别拒绝")
  void R39_EnforcesDepartmentScope() throws Exception {
    long createId = permissionIds.get("rbac.users.create");
    long loginId = permissionIds.get("rbac.login");
    long scopedRole = role("t11-create-scope", List.of(createId, loginId), true);
    account("t11-creator", childId, List.of(scopedRole));
    String creator = token("t11-creator");
    long before = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    // 祖先根部门在本人子树之外。
    assertError(
        request("POST", USERS, creator, createPayload("r39-outside-root", rootId)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    assertError(
        request("POST", USERS, creator, createPayload("r39-outside-sibling", siblingId)),
        403,
        "MANAGEMENT_SCOPE_DENIED");
    // 共同根范围请求未知部门返回404，其它范围统一范围拒绝。
    assertError(
        request("POST", USERS, token(ROOT), createPayload("r39-unknown", 999999999L)),
        404,
        "RESOURCE_NOT_FOUND");
    assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
  }

  /** 工号或手机号跨用户冲突返回409，失败后无部分记录。 */
  @Test
  @DisplayName("TC-R39 工号与手机号冲突整体回滚")
  void R39_RejectsLoginIdentifierConflicts() throws Exception {
    String admin = token(ROOT);
    long before = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    assertError(
        request("POST", USERS, admin, createPayload(EMPLOYEE, childId)), 409, "DATA_CONFLICT");
    assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));

    Map<String, Object> first = createPayload("r39-phone-owner", childId);
    first.put("phone", "13900000001");
    success(request("POST", USERS, admin, first), 201);
    Map<String, Object> duplicate = createPayload("r39-phone-dup", childId);
    duplicate.put("phone", "13900000001");
    long afterFirst = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    assertError(request("POST", USERS, admin, duplicate), 409, "DATA_CONFLICT");
    assertEquals(afterFirst, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
    assertEquals(
        1,
        jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE phone=?", Long.class, "13900000001"));
  }

  /** 空白手机号不参与唯一性检查，按空值落库。 */
  @Test
  @DisplayName("TC-R39 空白手机号不占唯一值")
  void R39_BlankPhoneStoredAsNull() throws Exception {
    Map<String, Object> payload = createPayload("r39-blank-phone", grandchildId);
    payload.put("phone", "   ");
    JsonNode created = success(request("POST", USERS, token(ROOT), payload), 201);
    assertNull(
        jdbc.queryForObject(
            "SELECT phone FROM users WHERE id=?", String.class, created.get("id").asLong()));
  }

  /** 输入格式错误在写入前返回400。 */
  @Test
  @DisplayName("TC-R39 非法输入拒绝且无写入")
  void R39_RejectsInvalidInput() throws Exception {
    String admin = token(ROOT);
    long before = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    Map<String, Object> missingPassword = createPayload("r39-missing-password", childId);
    missingPassword.remove("password");
    assertError(request("POST", USERS, admin, missingPassword), 400, "INVALID_ARGUMENT");
    Map<String, Object> blankUsername = createPayload("   ", childId);
    assertError(request("POST", USERS, admin, blankUsername), 400, "INVALID_ARGUMENT");
    Map<String, Object> longPassword = createPayload("r39-long-password", childId);
    longPassword.put("password", "密".repeat(25));
    assertError(request("POST", USERS, admin, longPassword), 400, "INVALID_ARGUMENT");
    assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
  }

  private Map<String, Object> createPayload(String username, long departmentId) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("name", "新增" + username);
    payload.put("departmentId", departmentId);
    payload.put("password", NEW_PASSWORD);
    return payload;
  }
}
