package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 通过真实接口验证叶子菜单转换与数据库中的父子约束。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R18FunctionalLeafConversionTest extends ResourceContractFixture {
  /** 同一个菜单在移走最后一项子权限前后，转换结果应当不同。 */
  @Test
  @DisplayName("TC-R18 有子项的菜单不能改成按钮，移走最后一项后允许转换并持久化")
  void R18_convertOnlyAfterMovingLastChild() throws Exception {
    String admin = token("t07-admin");
    long menu = extraPermission("convert-menu", PermissionType.MENU, List.of());
    long child = extraPermission("move-button", PermissionType.BUTTON, List.of());
    String target = PERMISSIONS + "/" + menu;
    String item = PERMISSIONS + "/" + child;
    Map<String, String> convert = Map.of("type", "BUTTON");
    data(request("PATCH", item, admin, Map.of("parentId", menu)));
    assertError(request("PATCH", target, admin, convert), 400, "INVALID_ARGUMENT");
    assertEquals(PermissionType.MENU, permissions.findById(menu).orElseThrow().getType());
    data(request("PATCH", item, admin, Map.of("parentId", permissionIds.get("rbac.workspace"))));
    assertEquals("BUTTON", data(request("PATCH", target, admin, convert)).path("type").asText());
    assertEquals(PermissionType.BUTTON, permissions.findById(menu).orElseThrow().getType());
  }
}
