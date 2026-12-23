package com.municipal.rbaccore.r16;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.security.IdentityTokenStore;
import com.municipal.rbaccore.shared.DeletionContractFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/** 在隔离库验证应用登记的删除、引用保护和提交后按受众撤销。 */
class R16ApplicationDeletionContractTest extends DeletionContractFixture {
  @Autowired
  private IdentityTokenStore tokens;

  /** 删除与停用必须使用不同路径。 */
  private static String registration(long id) {
    return SYSTEMS + "/" + id + "/registration";
  }

  /** 通过正式登记接口创建只带默认登录资格的应用。 */
  private long register(String admin) {
    ResponseEntity<JsonNode> created = call(HttpMethod.POST, SYSTEMS, admin,
        Map.of("code", "books", "name", "图书", "entryUrl", "https://books.example"));
    assertEquals(201, created.getStatusCode().value(), String.valueOf(created.getBody()));
    return created.getBody().at("/data/id").asLong();
  }

  /** 核对应用、入口资料及独立登录权限的事务一致性。 */
  private void checkRows(long id, int count) {
    assertEquals(count, jdbc.queryForObject(
        "SELECT COUNT(*) FROM systems WHERE id=?", Integer.class, id));
    assertEquals(count, jdbc.queryForObject(
        "SELECT COUNT(*) FROM application_profiles WHERE system_id=?", Integer.class, id));
    assertEquals(count, jdbc.queryForObject(
        "SELECT COUNT(*) FROM permissions WHERE system_id=? AND code='LOGIN'", Integer.class, id));
  }

  /** 最后一条删除失败时，先前清除的入口资料和登录资格必须一并恢复。 */
  @Test
  @DisplayName("TC-R16 删除应用遇到数据库引用冲突时整组回滚")
  void R16_deleteConflictRestoresRegistration() {
    String admin = token(1);
    long id = register(admin);
    rejectDeleteConflict("systems", registration(id), admin);
    checkRows(id, 1);
  }

  /** 验证停用可恢复，删除后即使同编码重新登记也不能沿用旧会话。 */
  @Test
  @DisplayName("TC-R16 仅登录资格的启用或停用应用可删除，同码重建隔离新旧登录")
  void R16_deleteAndRegisterAgain() {
    String admin = token(1);
    long id = register(admin);
    String old = "Bearer " + tokens.beginLogin().issue(1L, "books");
    IdentityTokenStore.LoginAttempt pending = tokens.beginLogin();
    deleted(registration(id), admin);
    checkRows(id, 0);
    rejected(registration(id), admin, 403, "MANAGEMENT_SCOPE_DENIED");
    long fresh = register(admin);
    assertNotEquals(id, fresh);
    assertThrows(BusinessException.class, () -> tokens.requireForSystem(old, "books"));
    assertThrows(BusinessException.class, () -> pending.issue(1L, "books"));
    String current = "Bearer " + tokens.beginLogin().issue(1L, "books");
    assertEquals(1L, tokens.requireForSystem(current, "books"));
    assertEquals(200, call(HttpMethod.DELETE, SYSTEMS + "/" + fresh, admin, null)
        .getStatusCode().value());
    checkRows(fresh, 1);
    deleted(registration(fresh), admin);
    checkRows(fresh, 0);
  }

  /** 根锁后的保底检查失败时，应用、入口、登录资格和会话必须一起保留。 */
  @Test
  @DisplayName("TC-R16 删除导致维护者校验失败时回滚，已有会话仍可识别")
  void R16_keepSessionOnRollback() {
    String admin = token(1);
    long id = register(admin);
    String previous = "Bearer " + tokens.beginLogin().issue(1L, "books");
    revokeAdminPermission("rbac.users.read");
    rejected(registration(id), admin, 409, "LAST_ADMIN_REQUIRED");
    checkRows(id, 1);
    assertEquals(1L, tokens.requireForSystem(previous, "books"));
  }

  /** 即使有删除权限，也不能删除系统本身或包含预置角色的外部应用。 */
  @Test
  @DisplayName("TC-R16 管理系统与含预置角色的应用受保护，普通应用删除单独授权")
  void R16_protectApplicationsAndRequirePermission() {
    String admin = token(1);
    rejected(registration(1), admin, 409, "APPLICATION_PROTECTED");
    fixtureData().role(5L, "preset", "预置", "APPLICATION_PRESET", null, null, 2L);
    rejected(registration(2), admin, 409, "APPLICATION_PROTECTED");
    long id = register(admin);
    checkAccess(R16ApplicationDeletionContractTest::registration, id, "rbac.systems.delete");
    checkRows(id, 1);
  }

  /** 逐次只保留一种引用，确认各项均能独立阻止删除。 */
  @Test
  @DisplayName("TC-R16 角色授权、约束、业务权限、接口和映射均阻止删除")
  void R16_rejectAllReferences() {
    String admin = token(1);
    long id = register(admin);
    String path = registration(id);
    long login = jdbc.queryForObject(
        "SELECT id FROM permissions WHERE system_id=?", Long.class, id);
    jdbc.update("INSERT INTO role_permissions VALUES(4,?)", login);
    fixtureData().rolePermissions(4);
    assertTrue(rejected(path, admin, 409, "APPLICATION_IN_USE").contains("角色"));
    assertEquals(1, jdbc.update("DELETE FROM role_permissions WHERE role_id=4"));
    fixtureData().rolePermissions(4);
    jdbc.update("INSERT INTO role_constraints(id,name,relation_kind,rule_type)"
        + " VALUES(11,'权限互斥','ROLE_PERMISSION','MUTEX')");
    jdbc.update("INSERT INTO role_constraint_permissions VALUES(11,?,0),(11,999,0)", login);
    assertTrue(rejected(path, admin, 409, "APPLICATION_IN_USE").contains("约束"));
    assertEquals(1, jdbc.update("DELETE FROM role_constraints WHERE id=11"));
    jdbc.update("INSERT INTO permissions(system_id,code,name,type,enabled)"
        + " VALUES(?,'read','阅读','MENU',0)", id);
    rejected(path, admin, 409, "APPLICATION_IN_USE");
    assertEquals(1, jdbc.update("DELETE FROM permissions WHERE system_id=? AND code='read'", id));
    jdbc.update("INSERT INTO api_resources(system_id,http_method,path_template,enabled)"
        + " VALUES(?,'GET','/books',0)", id);
    rejected(path, admin, 409, "APPLICATION_IN_USE");
    assertEquals(1, jdbc.update("DELETE FROM api_resources WHERE system_id=?", id));
    // 即使历史映射错误地跨应用，也不能绕过引用保护。
    jdbc.update("INSERT INTO permission_apis SELECT ?,MIN(id) FROM api_resources", login);
    rejected(path, admin, 409, "APPLICATION_IN_USE");
    checkRows(id, 1);
  }
}
