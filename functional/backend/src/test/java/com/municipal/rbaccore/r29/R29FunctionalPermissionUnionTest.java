package com.municipal.rbaccore.r29;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.shared.FunctionalPersonnelFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 不同员工共享一个角色时，各自的权限并集独立计算。 */
class R29FunctionalPermissionUnionTest extends FunctionalPersonnelFixture {
  private static final String SELF_PERMISSIONS = "/api/me/permissions";

  /** 两个角色授予同一权限，撤回共享角色后只有目标员工的来源发生变化。 */
  @Test
  @DisplayName("TC-R29 重叠权限只出现一次，撤回共享角色不影响另一名员工")
  void R29_permissionUnion() throws Exception {
    List<Long> read = List.of(permissionIds.get("rbac.users.read"));
    long shared = role("shared-reader", read, true);
    long second = role("second-reader", read, true);
    account("first-reader", grandchildId, List.of(shared));
    long user = account("both-readers", grandchildId, List.of(shared, second));
    String firstToken = token("first-reader");
    String bothToken = token("both-readers");
    assertEquals(List.of("shared-reader"), sources(firstToken));
    assertEquals(List.of("second-reader", "shared-reader"), sources(bothToken));

    success(request("PUT", userRoles(user), token(ROOT), Map.of("ids", List.of(second))), 200);
    assertEquals(List.of("second-reader"), sources(bothToken));
    assertEquals(List.of("shared-reader"), sources(firstToken));
  }

  /** 独立检查权限条数和完整来源列表，避免集合转换掩盖重复结果。 */
  private List<String> sources(String token) throws Exception {
    JsonNode self = success(request("GET", SELF_PERMISSIONS, token, null), 200);
    List<JsonNode> matches = self.required("permissions").valueStream()
        .filter(item -> "rbac.users.read".equals(item.required("code").asText()))
        .toList();
    assertEquals(1, matches.size());
    return matches.getFirst().required("sources").findValuesAsText("roleCode").stream()
        .sorted().toList();
  }
}
