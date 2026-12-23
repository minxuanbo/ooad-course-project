package com.municipal.rbaccore.r13;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.UserEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.UserJpaRepository;
import com.municipal.rbaccore.shared.PersonnelManagementHttpFixture;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;

/** R13 通过真实 HTTP 下载模板、预检并批量新增员工，核对部门范围、标识冲突和整批回滚。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
@Import(PersonnelManagementHttpFixture.LockFixtures.class)
class R13EmployeeImportHttpTest extends PersonnelManagementHttpFixture {
  private static final String PATH = USERS + "/import/";
  private static final String PERMISSION = "rbac.users.import";
  private static final String PASSWORD = "密".repeat(24);

  @Autowired
  private TestRestTemplate client;

  @Autowired
  private PasswordEncoder hasher;

  @Autowired
  private UserJpaRepository accounts;

  /** 只授导入和登录，模板仅列本部门及下级，写入时一人一盐且无直接角色。 */
  @Test
  @DisplayName("TC-R13 模板按范围下载，预检不入库，确认后新员工无角色并保护个人资料")
  void R13_importsScopedEmployees() throws Exception {
    String bearer = importer();
    byte[] template = template(bearer);
    List<String> choices = choices(template);
    assertEquals(2, choices.size());
    assertTrue(choices.contains(department()));
    assertTrue(choices.contains("工程部 / 道路组（#" + grandchildId + "）"));
    byte[] batch = fill(template,
        new String[]{" 00123 ", " 员工甲 ", department(), "13000001234", "工程师"},
        new String[]{"00124", "员工乙", choices.stream().filter(d -> !d.equals(department()))
            .findFirst().orElseThrow(), "", ""});
    long before = accounts.count();
    JsonNode preview = success(upload(bearer, batch, null), 200);
    assertEquals(2, preview.required("total").asInt());
    assertEquals(2, preview.required("valid").asInt());
    assertTrue(preview.required("errors").isEmpty());
    assertEquals(before, accounts.count());
    ResponseEntity<String> confirmation = upload(bearer, batch, PASSWORD);
    assertEquals(2, success(confirmation, 201).required("created").asInt());
    assertFalse(confirmation.getBody().contains(PASSWORD));
    Document event = auditOne(confirmation.getHeaders().getFirst("X-Request-Id"));
    assertEquals(201, event.getInteger("http_status"));
    assertEquals(PATH + "confirm", event.getString("request_path"));
    assertFalse(event.toJson().contains(PASSWORD));
    assertFalse(event.toJson().contains("13000001234"));
    assertEquals(before + 2, accounts.count());
    new TransactionTemplate(transactions).executeWithoutResult(tx -> {
      UserEntity first = accounts.findByUsernameOrPhone("00123", "00123").getFirst();
      UserEntity second = accounts.findByUsernameOrPhone("00124", "00124").getFirst();
      assertEquals("员工甲", first.getName());
      assertEquals("13000001234", first.getPhone());
      assertEquals("工程师", first.getPosition());
      assertEquals(childId, first.getDepartment().getId());
      assertEquals(grandchildId, second.getDepartment().getId());
      assertTrue(first.isEnabled() && second.isEnabled());
      assertTrue(first.getRoles().isEmpty() && second.getRoles().isEmpty());
      assertNull(second.getPhone());
      assertNotEquals(first.getPasswordHash(), second.getPasswordHash());
      assertTrue(hasher.matches(PASSWORD, first.getPasswordHash()));
      assertTrue(hasher.matches(PASSWORD, second.getPasswordHash()));
      assertEquals(Set.of("00123"), accounts.occupiedIdentifiers(Set.of("00123", "unused")));
      assertEquals(Set.of("13000001234"),
          accounts.occupiedIdentifiers(Set.of("13000001234", "unused")));
      assertEquals(0, jdbc.queryForObject(
          "SELECT COUNT(*) FROM users WHERE username=? AND (name=? OR phone=?)",
          Integer.class, "00123", first.getName(), first.getPhone()));
    });
    assertError(upload(bearer, batch, PASSWORD), 400, "INVALID_ARGUMENT");
    assertEquals(before + 2, accounts.count());
  }

  /** 同一行的工号和手机可相同，但预检后删除的部门不能再用于确认。 */
  @Test
  @DisplayName("TC-R13 根部门模板列出完整路径，部门删除后旧表格不能用于新增员工")
  void R13_rechecksDepartmentOnConfirmation() throws Exception {
    String bearer = token(ROOT);
    jdbc.update("INSERT INTO departments(code,name,parent_id,type)"
        + " VALUES ('temp-r13','临时部',?,'DEPARTMENT')", rootId);
    long id = jdbc.queryForObject("SELECT id FROM departments WHERE code='temp-r13'", Long.class);
    byte[] template = template(bearer);
    List<String> choices = choices(template);
    String option = "核实根部门 / 临时部（#" + id + "）";
    assertTrue(choices.contains("核实根部门（#" + rootId + "）"));
    assertTrue(choices.contains(option));
    byte[] batch = fill(template,
        new String[]{"13000001235", "甲", option, "13000001235", ""});
    long before = accounts.count();
    assertEquals(1, success(upload(bearer, batch, null), 200).required("valid").asInt());
    assertEquals(1, jdbc.update("UPDATE departments SET deleted=1 WHERE id=?", id));
    assertFalse(choices(template(bearer)).contains(option));
    JsonNode preview = success(upload(bearer, batch, null), 200);
    assertEquals(0, preview.required("valid").asInt());
    assertTrue(preview.required("errors").get(0).required("message").asText().contains("部门"));
    assertError(upload(bearer, batch, PASSWORD), 400, "INVALID_ARGUMENT");
    assertEquals(before, accounts.count());
  }

  /** 同时检查行号、越界、文件内跨列碰撞、已有账号和字段长度，不得只保存正确行。 */
  @Test
  @DisplayName("TC-R13 错误按行列出，越界和跨账号登录标识重复使整批失败")
  void R13_previewsAllErrorsAndRejectsEntireBatch() throws Exception {
    String bearer = importer();
    String own = department();
    byte[] batch = fill(template(bearer),
        new String[]{"fresh", "新员工", own, "", ""},
        new String[]{"same", "甲", own, "001", ""},
        new String[]{"001", "乙", own, "", ""},
        new String[]{"outside", "丙", "财务部（#" + siblingId + "）", "", ""},
        new String[]{"conflict", "丁", own, EMPLOYEE, ""},
        new String[]{"missing", "  ", own, "", ""},
        new String[]{"x".repeat(101), "戊", own, "", ""},
        new String[]{"phone", "己", own, "0".repeat(33), ""},
        new String[]{"position", "庚", own, "", "岗".repeat(192)});
    long before = accounts.count();
    JsonNode preview = success(upload(bearer, batch, null), 200);
    assertEquals(9, preview.required("total").asInt());
    assertEquals(1, preview.required("valid").asInt());
    JsonNode errors = preview.required("errors");
    assertEquals(8, errors.size());
    for (int i = 0; i < errors.size(); i++) {
      assertEquals(i + 3, errors.get(i).required("row").asInt());
      assertFalse(errors.get(i).required("message").asText().isBlank());
    }
    assertEquals("same", errors.get(0).required("username").asText());
    assertTrue(errors.get(2).required("message").asText().contains("部门"));
    assertError(upload(bearer, batch, PASSWORD), 400, "INVALID_ARGUMENT");
    assertEquals(before, accounts.count());
  }

  /** 不信任预检结果，确认需复核已被占用的登录标识，文件和密码错误均应无副作用。 */
  @Test
  @DisplayName("TC-R13 确认复核最新占用，拒绝空文件、空口令和超过 72 字节的口令")
  void R13_revalidatesBeforeCommit() throws Exception {
    String bearer = importer();
    byte[] batch = fill(template(bearer), new String[]{"other", "甲", department(), "new-id", ""});
    assertEquals(1, success(upload(bearer, batch, null), 200).required("valid").asInt());
    assertError(upload(bearer, new byte[0], null), 400, "INVALID_ARGUMENT");
    assertError(upload(bearer, batch, " "), 400, "INVALID_ARGUMENT");
    assertError(upload(bearer, batch, PASSWORD + "x"), 400, "INVALID_ARGUMENT");
    account("new-id", siblingId, List.of());
    assertError(upload(bearer, batch, PASSWORD), 400, "INVALID_ARGUMENT");
    assertTrue(accounts.findByUsernameOrPhone("other", "other").isEmpty());
  }

  /** 第二条记录触发真实数据库唯一约束异常，第一条已执行的插入也必须回滚。 */
  @Test
  @DisplayName("TC-R13 批次中途数据库拒绝写入，整批回滚并记录失败审计")
  void R13_rollsBackEarlierRows() throws Exception {
    String bearer = importer();
    byte[] batch = fill(template(bearer),
        new String[]{"first", "甲", department(), "", ""},
        new String[]{"blocked", "乙", department(), "", ""});
    long before = accounts.count();
    jdbc.execute("CREATE TRIGGER reject_imported_user BEFORE INSERT ON users FOR EACH ROW"
        + " BEGIN IF NEW.username='blocked' THEN SIGNAL SQLSTATE '23000'"
        + " SET MYSQL_ERRNO=1062, MESSAGE_TEXT='forced conflict'; END IF; END");
    try {
      ResponseEntity<String> failure = upload(bearer, batch, PASSWORD);
      assertError(failure, 409, "DATA_CONFLICT");
      assertEquals(before, accounts.count());
      Document event = auditOne(failure.getHeaders().getFirst("X-Request-Id"));
      assertEquals(409, event.getInteger("http_status"));
      assertEquals("DATA_CONFLICT", event.getString("reason"));
    } finally {
      jdbc.execute("DROP TRIGGER IF EXISTS reject_imported_user");
    }
  }

  /** 导入与单人新增互不替代，且权限在提交等待共同根锁期间可被撤销。 */
  @Test
  @DisplayName("TC-R13 单人新增不授予导入，等待根锁时撤权使确认失败")
  void R13_rechecksPermissionInsideLock() throws Exception {
    String bearer = importer();
    byte[] batch = fill(template(bearer), new String[]{"late", "甲", department(), "", ""});
    long grant = role("only-create", List.of(permissionIds.get("rbac.users.create")), true);
    account("only-create", childId, List.of(grant));
    String creator = token("only-create");
    assertError(request("GET", PATH + "template", creator, null), 403, "PERMISSION_DENIED");
    assertError(upload(creator, batch, null), 403, "PERMISSION_DENIED");
    assertError(upload(creator, batch, PASSWORD), 403, "PERMISSION_DENIED");
    CountDownLatch entered = new CountDownLatch(1);
    observedLock.entered.set(entered);
    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      Future<ResponseEntity<String>> pending = new TransactionTemplate(transactions).execute(tx -> {
        departments.lockById(rootId).orElseThrow();
        Future<ResponseEntity<String>> response = executor.submit(() -> upload(bearer, batch, PASSWORD));
        try {
          assertTrue(entered.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException(exception);
        }
        long grantId = jdbc.queryForObject("SELECT id FROM roles WHERE code='import-only'", Long.class);
        assertEquals(1, jdbc.update(
            "DELETE FROM role_permissions WHERE role_id=? AND permission_id=?",
            grantId, permissionIds.get(PERMISSION)));
        fixtureData().rolePermissions(grantId);
        return response;
      });
      assertError(pending.get(15, TimeUnit.SECONDS), 403, "PERMISSION_DENIED");
      assertTrue(accounts.findByUsernameOrPhone("late", "late").isEmpty());
    } finally {
      observedLock.entered.set(null);
    }
  }

  /** 测试凭据不含人员查询、单建或授予角色能力。 */
  private String importer() throws Exception {
    long id = role("import-only", List.of(permissionIds.get(PERMISSION)), true);
    account("importer", childId, List.of(id));
    return token("importer");
  }

  /** 一级部门选项也必须携带稳定编号。 */
  private String department() {
    return "工程部（#" + childId + "）";
  }

  /** 验证下载返回真实 Excel 二进制而非 JSON 成功包装。 */
  private byte[] template(String bearer) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.AUTHORIZATION, bearer);
    ResponseEntity<byte[]> result = client.exchange(PATH + "template", HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    assertEquals(200, result.getStatusCode().value());
    assertTrue(result.getHeaders().getContentDisposition().isAttachment());
    return result.getBody();
  }

  /** 读取模板中实际提供给员工导入下拉框的部门选项。 */
  private List<String> choices(byte[] template) throws Exception {
    List<String> choices = new ArrayList<>();
    try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(template))) {
      book.getSheet("部门目录").forEach(row -> choices.add(row.getCell(0).getStringCellValue()));
    }
    return choices;
  }

  /** 复用服务端的真实模板，避免测试生成另一份表头规范。 */
  private byte[] fill(byte[] template, String[]... employees) throws Exception {
    try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(template));
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      for (int i = 0; i < employees.length; i++) {
        Row row = book.getSheetAt(0).createRow(i + 1);
        for (int j = 0; j < employees[i].length; j++) row.createCell(j).setCellValue(employees[i][j]);
      }
      book.write(output);
      return output.toByteArray();
    }
  }

  /** 初始密码只作为确认请求的独立表单部分，绝不写入表格或查询参数。 */
  private ResponseEntity<String> upload(String bearer, byte[] file, String password) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.AUTHORIZATION, bearer);
    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
    LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<String, Object>();
    form.add("file", new ByteArrayResource(file) {
      /** 使用带扩展名的表单文件名，便于服务器按文件接收。 */
      @Override
      public String getFilename() {
        return "employees.xlsx";
      }
    });
    if (password != null) form.add("initialPassword", password);
    return client.postForEntity(PATH + (password == null ? "preview" : "confirm"),
        new HttpEntity<>(form, headers), String.class);
  }
}
