package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApplicationSystemEntity;
import com.municipal.rbaccore.infrastructure.persistence.entity.PermissionEntity;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 验证资源关联与授权按应用隔离。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R21ResourceContractTest extends ResourceContractFixture {
  /** 目录、直接目标和关联输入的系统边界使用不同的已评审错误语义。 */
  @Test
  @DisplayName("TC-R21 登记应用可维护，跨系统关联400且不改变映射")
  void R21_IsolatesExternalSystems() throws Exception {
    long[] foreign =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  ApplicationSystemEntity system =
                      systems.save(new ApplicationSystemEntity("t07-external", "另一个业务系统"));
                  ApiResourceEntity api = apis.save(new ApiResourceEntity(system, "GET", USERS));
                  PermissionEntity permission =
                      permissions.save(
                          new PermissionEntity(
                              system, "t07-foreign", "外系统测试权限", PermissionType.MENU));
                  permission.mapApi(api);
                  return new long[] {system.getId(), permission.getId(), api.getId()};
                });
    String token = token("t07-admin");
    assertEquals(2, data(request("GET", SYSTEMS, token, null)).size());
    for (String path :
        List.of(
            TREE + "?systemId=" + foreign[0],
            APIS + "?systemId=" + foreign[0],
            mapping(foreign[1]))) {
      data(request("GET", path, token, null));
    }
    data(request("PATCH", PERMISSIONS + "/" + foreign[1], token, Map.of("enabled", false)));
    data(request("PATCH", APIS + "/" + foreign[2], token, Map.of("enabled", false)));
    long target = permissionIds.get("rbac.logs.read");
    List<Long> original = savedApiIds(target);
    assertError(
        request(
            "PUT", mapping(target), token, Map.of("ids", List.of(original.getFirst(), foreign[2]))),
        400,
        "INVALID_ARGUMENT");
    assertError(
        request("PATCH", PERMISSIONS + "/" + target, token, Map.of("parentId", foreign[1])),
        400,
        "INVALID_ARGUMENT");
    assertEquals(original, savedApiIds(target));
  }
}
