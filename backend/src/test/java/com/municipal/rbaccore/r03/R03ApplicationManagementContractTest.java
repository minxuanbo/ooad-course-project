package com.municipal.rbaccore.r03;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.ApplicationManagementContractFixture;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证管理端登录资格与菜单操作访问分别授权。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R03ApplicationManagementContractTest extends ApplicationManagementContractFixture {
  private static final String ROLE_LIST = "/api/roles";

  /** 登录资格与某个菜单的实际API各自独立，不凭岗位或角色名称准入。 */
  @Test
  @DisplayName("TC-R03 只授登录可进入空工作区，加单菜单才可查询该菜单")
  void R03_LoginOnlyAndSingleMenu() {
    jdbc.update("DELETE FROM role_permissions WHERE role_id=2");
    jdbc.update(
        "INSERT INTO role_permissions SELECT 2,id FROM permissions WHERE code='rbac.login'");
    fixtureData().rolePermissions(2);
    String reader = token(2);
    assertEquals(200, call(HttpMethod.GET, ME, reader, null).getStatusCode().value());
    assertEquals(403, call(HttpMethod.GET, USERS, reader, null).getStatusCode().value());
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(800,1,'single.menu','单个菜单','MENU',1)");
    jdbc.update(
        "INSERT INTO permission_apis SELECT 800,id FROM api_resources WHERE http_method='GET' AND"
            + " path_template='/api/users'");
    jdbc.update("INSERT INTO role_permissions VALUES(2,800)");
    fixtureData().rolePermissions(2);
    assertEquals(200, call(HttpMethod.GET, USERS, reader, null).getStatusCode().value());
    assertEquals(
        403,
        call(HttpMethod.POST, ROLE_LIST, reader, Map.of("code", "denied", "name", "不可创建"))
            .getStatusCode()
            .value());
    jdbc.update(
        "DELETE FROM role_permissions WHERE role_id=2 AND permission_id IN (SELECT id FROM"
            + " permissions WHERE code='rbac.login')");
    fixtureData().rolePermissions(2);
    assertEquals(403, call(HttpMethod.GET, ME, reader, null).getStatusCode().value());
  }
}
