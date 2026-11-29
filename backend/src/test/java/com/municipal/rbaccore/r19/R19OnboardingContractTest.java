package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OnboardingContractFixture;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

/** 验证权限树、操作标识及映射的配置边界。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.config.name=application-core-user-test",
      "app.identity.enabled=true",
      "app.identity.allowed-origins=http://localhost:5174"
    })
@ActiveProfiles("core-user-test")
class R19OnboardingContractTest extends OnboardingContractFixture {
  /** 关联错误返回配置错误列表，完成时拒绝且不留下半成品。 */
  @Test
  @DisplayName("TC-R19 重复项、循环、跨草稿映射及缺登录资格均不能发布")
  void R19_InvalidConfigurationReferences() {
    String admin = token();
    List<java.util.function.Consumer<Map<String, Object>>> cases = new ArrayList<>();
    cases.add(
        value -> rows(value, "apis").add(new LinkedHashMap<>(rows(value, "apis").getFirst())));
    cases.add(
        value ->
            rows(value, "permissions")
                .add(new LinkedHashMap<>(rows(value, "permissions").getFirst())));
    cases.add(value -> rows(value, "permissions").removeFirst());
    cases.add(value -> rows(value, "permissions").get(3).put("apiKeys", List.of("GET /missing")));
    cases.add(
        value ->
            rows(value, "permissions")
                .get(3)
                .put("apiKeys", List.of("GET /documents", "GET /documents")));
    cases.add(value -> rows(value, "permissions").get(3).put("apiKeys", List.of()));
    cases.add(value -> rows(value, "apis").getFirst().put("enabled", false));
    cases.add(value -> rows(value, "permissions").get(2).put("parentCode", "DOC_MENU"));
    cases.add(value -> rows(value, "permissions").get(3).put("parentCode", "missing"));
    cases.add(value -> rows(value, "permissions").get(3).put("parentCode", "LOGIN"));
    cases.add(value -> value.put("loginPermissionCode", "missing"));
    cases.add(value -> rows(value, "permissions").get(1).put("enabled", false));
    cases.add(value -> rows(value, "permissions").get(1).put("type", "API"));
    cases.add(value -> rows(value, "permissions").get(1).put("apiKeys", List.of("GET /documents")));
    cases.add(
        value ->
            rows(value, "operations")
                .add(new LinkedHashMap<>(rows(value, "operations").getFirst())));
    cases.add(
        value -> rows(value, "operations").getFirst().put("permissionRoles", List.of("missing")));
    cases.add(
        value ->
            rows(value, "operations")
                .getFirst()
                .put("permissionRoles", List.of("employee", "employee")));
    cases.add(value -> rows(value, "operations").getFirst().put("path", "/missing"));
    cases.add(
        value -> {
          rows(value, "permissions").get(3).put("type", "BUTTON");
          rows(value, "permissions").get(3).put("apiKeys", List.of());
        });
    cases.add(
        value ->
            rows(value, "roleGrants")
                .add(new LinkedHashMap<>(rows(value, "roleGrants").getFirst())));
    cases.add(value -> rows(value, "roleGrants").getFirst().put("roleId", 999999));
    cases.add(
        value -> rows(value, "roleGrants").getFirst().put("permissionCodes", List.of("missing")));
    cases.add(
        value ->
            rows(value, "roleGrants").getFirst().put("permissionCodes", List.of("LOGIN", "LOGIN")));
    cases.add(value -> value.put("roleGrants", List.of()));
    for (java.util.function.Consumer<Map<String, Object>> mutation : cases) {
      Map<String, Object> desired = mutable(plan(admin));
      mutation.accept(desired);
      JsonNode report =
          call(HttpMethod.POST, WIZARD + "/check", admin, Map.of("plan", desired), 200)
              .path("data");
      assertFalse(report.path("configurationValid").asBoolean(), desired.toString());
      assertFalse(report.path("errors").isEmpty());
      call(
          HttpMethod.POST,
          WIZARD + "/complete",
          admin,
          Map.of("plan", desired, "businessConfirmed", true, "revocationConfirmed", true),
          400);
    }
    assertEquals(
        0, jdbc.queryForObject("SELECT COUNT(*) FROM application_profiles", Integer.class));
    assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM api_operations", Integer.class));
  }
}
