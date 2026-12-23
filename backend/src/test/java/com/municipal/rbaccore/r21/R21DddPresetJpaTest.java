package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.ddd.JpaRoleRepositoryAdapter;
import com.municipal.rbaccore.service.ddd.domain.model.ApplicationSystem;
import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.shared.RoleManagementHttpFixture;
import java.util.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对领域仓储写回角色来源与候选过滤。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-role-test")
@ActiveProfiles("core-role-test")
@Import(RoleManagementHttpFixture.LockFixtures.class)
class R21DddPresetJpaTest extends RoleManagementHttpFixture {
  /** 通过领域仓储写回预置角色，并验证候选查询。 */
  @Test
  @DisplayName("TC-R21 领域仓储保存预置来源并排除不可授候选")
  void R21_DddPresetRoundTrip() {
    long preset =
        new TransactionTemplate(transactions)
            .execute(
                status -> {
                  JpaRoleRepositoryAdapter repository =
                      new com.municipal.rbaccore.infrastructure.persistence.ddd
                          .JpaRoleRepositoryAdapter(roles, permissions, departments, systems, users);
                  ApplicationSystem source = new ApplicationSystem(systemId, "rbac", "权限系统", true);
                  Role role =
                      new Role(
                          null,
                          "r25-preset",
                          "应用预置",
                          null,
                          true,
                          Set.of(),
                          Role.Type.APPLICATION_PRESET,
                          null,
                          source);
                  Role saved = repository.save(role);
                  assertEquals(source.id(), saved.application().id());
                  assertNull(saved.managementLevel());
                  com.municipal.rbaccore.infrastructure.persistence.ddd
                          .JpaAuthorizationRepositoryAdapter
                      authorization =
                          new com.municipal.rbaccore.infrastructure.persistence.ddd
                              .JpaAuthorizationRepositoryAdapter(users, roles, departments);
                  assertTrue(
                      authorization
                          .candidates(
                              new AuthorizationFacts.AssignableRoleCriteria(
                                  1, false, Set.of(), "r25-preset", 0, 20))
                          .items()
                          .isEmpty());
                  return saved.id();
                });
    assertTrue(preset > 0);
  }
}
