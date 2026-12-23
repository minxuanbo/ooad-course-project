package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.api.configuration.dto.ApplicationConfigurationPlanDTO;
import com.municipal.rbaccore.infrastructure.configuration.JsonApplicationConfigurationCodec;
import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import com.municipal.rbaccore.service.functional.core.ApplicationConfigurationDecision;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Grant;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Permission;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationSnapshot.RoleOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证应用接入资料、指纹、表单及地址配置的领域边界。 */
class R19FunctionalApplicationConfigurationMetadataBoundaryTest {
  /** 启用时复核保存的登录定义，不应因本次未修改配置就跳过有效性检查。 */
  @Test
  @DisplayName("TC-R19 已保存的登录资格必须启用、独立于权限树且不绑定接口")
  void R19_ValidateSavedLoginBeforeActivation() {
    List<String> mapping = List.of("GET /documents");
    for (Permission login :
        List.of(
            new Permission("LOGIN", "登录应用", "MENU", null, false, List.of()),
            new Permission("LOGIN", "登录应用", "API", null, true, mapping),
            new Permission("LOGIN", "登录应用", "MENU", null, true, mapping),
            new Permission("LOGIN", "登录应用", "MENU", "DOC_MENU", true, List.of()))) {
      List<String> errors = savedLoginProblems(login);
      assertEquals(1, errors.size(), login::toString);
      assertTrue(errors.get(0).contains("登录资格"), login::toString);
    }
    Permission root = new Permission("LOGIN", "登录应用", "MENU", " ", true, List.of());
    assertTrue(savedLoginProblems(root).isEmpty());
  }

  /** 使用同一份已保存配置复现启用校验，保留有效的业务菜单和接口。 */
  private List<String> savedLoginProblems(Permission login) {
    ApplicationConfigurationPlan saved =
        new ApplicationConfigurationPlan(
            "",
            null,
            "LOGIN",
            List.of(new ApplicationConfigurationPlan.Api("GET", "/documents", true)),
            List.of(login, new Permission("DOC_MENU", "文档管理", "MENU", null, true, List.of())),
            List.of());
    return ApplicationConfigurationDecision.problems(saved, saved, List.of());
  }

  /** 摘要失败时禁止发布，状态变化应改变指纹。 */
  @Test
  @DisplayName("TC-R19 序列化失败时拒绝生成配置指纹")
  void R19_FingerprintFailures() throws Exception {
    ObjectMapper broken = mock(ObjectMapper.class);
    when(broken.writeValueAsBytes(any()))
        .thenThrow(new JsonProcessingException("isolated-digest") {});
    ApplicationConfigurationPlan plan =
        new ApplicationConfigurationPlan("", null, null, List.of(), List.of(), List.of());
    assertThrows(
        IllegalStateException.class,
        () -> new JsonApplicationConfigurationCodec(broken).fingerprint(plan, List.of()));
    JsonApplicationConfigurationCodec codec = new JsonApplicationConfigurationCodec(new ObjectMapper());
    assertNotEquals(
        codec.fingerprint(plan, List.of("false")), codec.fingerprint(plan, List.of("true")));
  }

  /** 可空字段、两类HTTP协议及默认来源空项均有独立输入边界。 */
  @Test
  @DisplayName("TC-R19 入口地址不依赖浏览器完成校验")
  void R19_InputValueBoundaries() {
    for (String url :
        Arrays.asList(
            null, " ", "http://example.com", "https://example.com", "http:/missing-host")) {
      ApplicationConfigurationPlanDTO value =
          new ApplicationConfigurationPlanDTO(
              "a".repeat(64), url, "LOGIN", List.of(), List.of(), List.of());
      assertEquals(!"http:/missing-host".equals(url), value.isEntryUrlValid());
    }
    assertNotNull(
        new IdentityWebConfiguration(
                mock(ApplicationProfileJpaRepository.class),
                new String[] {"", "http://example.com"},
                "functional",
                false)
            .identityCors());
  }

  /** 指纹校验先于草稿，未提交和未改变的角色都不产生写入。 */
  @Test
  @DisplayName("TC-R19 过期草稿拒绝且不产生计划，有效草稿只写当前应用的变化")
  void R19_freezesChangesAndRejectsStaleDrafts() {
    Permission login = ApplicationConfigurationDecision.initialLogin();
    ApplicationConfigurationPlan current = new ApplicationConfigurationPlan("v1", null, "LOGIN", List.of(), List.of(login),
        List.of(new Grant(1L, List.of()), new Grant(2L, List.of("LOGIN")), new Grant(3L, List.of())));
    List<RoleOption> roles = List.of(new RoleOption(1L, "a", "甲", "CUSTOM", true),
        new RoleOption(2L, "b", "乙", "CUSTOM", true));
    ApplicationConfigurationPlan invalid = new ApplicationConfigurationPlan("v0", null, "LOGIN", List.of(), List.of(), List.of());
    assertInstanceOf(ApplicationConfigurationDecision.Stale.class, ApplicationConfigurationDecision.decide(current, invalid, roles));
    assertInstanceOf(ApplicationConfigurationDecision.Invalid.class,
        ApplicationConfigurationDecision.decide(current, invalid.withFingerprint("v1"), roles));
    List<String> codes = new ArrayList<>(List.of("LOGIN"));
    ApplicationConfigurationPlan desired = new ApplicationConfigurationPlan("v1", null, "LOGIN", List.of(), List.of(login),
        List.of(new Grant(1L, codes), new Grant(2L, codes)));
    ApplicationConfigurationDecision.Changes changes = assertInstanceOf(ApplicationConfigurationDecision.Changes.class,
        ApplicationConfigurationDecision.decide(current, desired, roles));
    codes.clear();
    assertEquals(changes, ApplicationConfigurationDecision.decide(current, desired, roles));
    assertEquals(List.of("LOGIN"), desired.roleGrants().getFirst().permissionCodes());
    assertThrows(UnsupportedOperationException.class, () -> desired.permissions().clear());
    assertThrows(UnsupportedOperationException.class, () -> desired.roleGrants().clear());
    assertEquals(List.of(new Grant(1L, List.of("LOGIN"))), changes.grants());
    assertThrows(UnsupportedOperationException.class, () -> changes.grants().getFirst().permissionCodes().clear());
  }
}
