package com.municipal.rbaccore.r41;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.RoleEntity;
import com.municipal.rbaccore.infrastructure.persistence.repository.RoleJpaRepository;
import com.municipal.rbaccore.service.functional.auth.FunctionalAuthenticationService;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleGraph;
import com.municipal.rbaccore.service.functional.role.FunctionalRoleHierarchyService;
import com.municipal.rbaccore.service.functional.security.FunctionalEffectivePermissionService;
import com.municipal.rbaccore.service.functional.security.FunctionalGlobalManagementAccess;
import com.municipal.rbaccore.service.functional.security.FunctionalPersonnelAuthority;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.role.RoleHierarchyUseCase;
import com.municipal.rbaccore.service.port.security.CurrentIdentity;
import com.municipal.rbaccore.service.port.security.RequestContext;
import com.municipal.rbaccore.service.structured.auth.StructuredAuthenticationService;
import com.municipal.rbaccore.service.structured.role.StructuredRoleGraph;
import com.municipal.rbaccore.service.structured.role.StructuredRoleHierarchyService;
import com.municipal.rbaccore.service.structured.security.StructuredEffectivePermissionService;
import com.municipal.rbaccore.service.structured.security.StructuredGlobalManagementAccess;
import com.municipal.rbaccore.service.structured.security.StructuredPersonnelAuthority;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 读取入口与候选过滤分别校验实际路由和全部有效父链。 */
class R41RoleGraphBoundaryTest {
  /** 没有服务端操作模板时，已识别身份也不得读取继承关系。 */
  @Test
  @DisplayName("TC-R41 结构化和函数式角色继承读取缺少操作上下文时均拒绝")
  void R41_RequiresRequestMetadataBeforeReadingRoles() {
    RequestContext context = mock(RequestContext.class);
    RoleJpaRepository roles = mock(RoleJpaRepository.class);
    CurrentIdentity actor = new CurrentIdentity(1L, "reader", 1L);
    StructuredAuthenticationService structured = mock(StructuredAuthenticationService.class);
    FunctionalAuthenticationService functional = mock(FunctionalAuthenticationService.class);
    when(structured.require("header")).thenReturn(actor);
    when(functional.require("header")).thenReturn(actor);
    for (RoleHierarchyUseCase service :
        List.of(
            new StructuredRoleHierarchyService(
                roles,
                mock(StructuredGlobalManagementAccess.class),
                mock(StructuredPersonnelAuthority.class),
                structured,
                mock(StructuredEffectivePermissionService.class),
                context),
            new FunctionalRoleHierarchyService(
                roles,
                mock(FunctionalGlobalManagementAccess.class),
                mock(FunctionalPersonnelAuthority.class),
                functional,
                mock(FunctionalEffectivePermissionService.class),
                context))) {
      BusinessException denied =
          assertThrows(BusinessException.class, () -> service.parents("header", 1L));
      assertEquals(401, denied.getStatus());
      assertEquals("SESSION_INVALID", denied.getCode());
    }
    verifyNoInteractions(roles);
  }

  /** 共同父角色只计一次，任何仍启用的越权路径都要排除对应候选。 */
  @Test
  @DisplayName("TC-R41 菱形继承按 ID 去重，停用全部中间分支才解除叶角色的候选限制")
  void R41_TracksAllActivePathsThroughDiamond() {
    RoleEntity root = role(1L);
    RoleEntity left = role(2L);
    RoleEntity right = role(3L);
    RoleEntity leaf = role(4L);
    left.replaceParents(List.of(root));
    right.replaceParents(List.of(root));
    leaf.replaceParents(List.of(left, right));
    List<RoleEntity> all = List.of(root, left, right, leaf);
    assertBlocked(all, Set.of(1L, 2L, 3L, 4L));
    left.setEnabled(false);
    assertBlocked(all, Set.of(1L, 3L, 4L));
    right.setEnabled(false);
    assertBlocked(all, Set.of(1L));
    assertEquals(
        Set.of(1L, 2L, 3L, 4L),
        StructuredRoleGraph.configuredIds(
            Set.of(4L), Map.of(4L, Set.of(2L, 3L), 2L, Set.of(1L), 3L, Set.of(1L))));
  }

  /** 同一组授权事实分别走两种独立的图实现。 */
  private void assertBlocked(List<RoleEntity> roles, Set<Long> expected) {
    assertEquals(
        expected, StructuredRoleGraph.excludedCandidates(roles, role -> role.getId() != 1L));
    assertEquals(
        expected, FunctionalRoleGraph.excludedCandidates(roles, role -> role.getId() != 1L));
  }

  /** 使用已分配的稳定编号构建最小实体关系图。 */
  private RoleEntity role(long id) {
    RoleEntity role = new RoleEntity("r" + id, "角色" + id);
    ReflectionTestUtils.setField(role, "id", id);
    return role;
  }
}
