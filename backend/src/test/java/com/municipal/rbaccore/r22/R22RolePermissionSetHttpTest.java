package com.municipal.rbaccore.r22;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 通过实际 HTTP 请求和数据库回读验证角色权限整体替换的原子性。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R22RolePermissionSetHttpTest extends RoleManagementHttpFixture {
  /** 关联数组先完整验证，已停用项可读可移除但不能重新授予。 */
  @Test
  @DisplayName("TC-R22 非法权限数组及停用权限不产生部分替换")
  void R22_RejectsInvalidPermissionSets() throws Exception {
    String admin = token("t09-admin");
    long userRead = permissionIds.get("rbac.users.read");
    long retired = permissionIds.get("rbac.logs.read");
    long target = account("t09-target", rootId, List.of(userRead, retired));
    jdbc.update("UPDATE permissions SET enabled=0 WHERE id=?", retired);
    assertEquals(3, success(request("GET", selected(target), admin, null), 200).get("ids").size());
    for (Object body :
        List.of(
            Map.of(),
            Collections.singletonMap("ids", null),
            Map.of("ids", 1),
            Map.of("ids", List.of(userRead, userRead)),
            Map.of("ids", Arrays.asList(userRead, null)),
            Map.of("ids", List.of("1")),
            Map.of("ids", List.of(1.5)),
            Map.of("ids", List.of(-1)),
            Map.of("ids", List.of(userRead, 99999999L)),
            Map.of("ids", List.of(userRead, retired)),
            Map.of("ids", List.of(), "uniqueIds", true))) {
      assertError(request("PUT", selected(target), admin, body), 400, "INVALID_ARGUMENT");
      assertEquals(
          List.of(userRead, retired, permissionIds.get("rbac.login")).stream().sorted().toList(),
          savedIds(target));
    }

    success(request("PUT", selected(target), admin, Map.of("ids", List.of(userRead))), 200);
    assertEquals(List.of(userRead), savedIds(target));
  }
}
