package com.municipal.rbaccore.r22;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.entity.*;
import com.municipal.rbaccore.infrastructure.persistence.repository.*;
import com.municipal.rbaccore.service.ddd.domain.model.*;
import com.municipal.rbaccore.service.ddd.domain.repository.*;
import com.municipal.rbaccore.service.port.identity.*;
import com.municipal.rbaccore.service.port.resource.PermissionType;
import com.municipal.rbaccore.service.port.security.*;
import com.municipal.rbaccore.shared.IdentityReadFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 验证外部身份权限投影排除不可用应用和映射。 */
class R22IdentityBoundaryTest extends IdentityReadFixture {
  /** 目录快照与权限快照不一致时，停用或待接入权限所属应用均不能导出。 */
  @Test
  @DisplayName("TC-R22 structured权限所属应用停用或待接入不能贡献短码")
  void R22_inconsistentPermissionApplicationIsNotExported() {
    for (boolean pending : List.of(true, false)) {
      Fixture f = new Fixture();
      ApplicationSystemEntity stale = new ApplicationSystemEntity(SYSTEM, "陈旧应用快照");
      ReflectionTestUtils.setField(stale, "id", 1L);
      if (pending)
        stale.setConnectionStatus(
            com.municipal.rbaccore.service.port.resource.ConnectionStatus.PENDING);
      else stale.setEnabled(false);
      PermissionEntity broken = new PermissionEntity(stale, "stale", "不应导出", PermissionType.MENU);
      ReflectionTestUtils.setField(broken, "id", 2L);
      when(f.permissionRows.directPermissions(1L, Set.of(1L), Set.of(SYSTEM)))
          .thenReturn(List.of(f.entityPermission, broken));
      assertEquals(List.of("directory"), f.structured.current(HEADER).permissions());
    }
  }

  /** 启用的权限映射到停用或另一系统API时，不得导出可用短码。 */
  @Test
  @DisplayName("TC-R22 结构化短码拒绝停用系统和跨系统API映射")
  void R22_invalidApiSystemDoesNotExportShortCode() {
    for (boolean disabled : new boolean[] {true, false}) {
      Fixture f = new Fixture();
      ApplicationSystemEntity foreign = new ApplicationSystemEntity("different", "另一应用");
      ReflectionTestUtils.setField(foreign, "id", 2L);
      foreign.setEnabled(!disabled);
      ApiResourceEntity invalid = new ApiResourceEntity(f.entitySystem, "GET", INVALID_API);
      PermissionEntity broken =
          new PermissionEntity(f.entitySystem, "broken", "坏映射", PermissionType.API);
      broken.mapApi(invalid);
      // 仓储可能读到历史坏关联；实体写入口本身已拒绝跨系统映射。
      ReflectionTestUtils.setField(invalid, "system", foreign);
      ReflectionTestUtils.setField(broken, "id", 2L);
      when(f.permissionRows.directPermissions(1L, Set.of(1L), Set.of(SYSTEM)))
          .thenReturn(List.of(f.entityPermission, broken));
      ApplicationIdentityResult result = f.structured.current(HEADER);
      assertEquals(List.of("directory"), result.permissions());
      assertFalse(result.permissionApis().containsKey("broken"));
    }
  }

  /** 两策略使用各自事实模型，统一外部端口只提供目录和令牌输入。 */
  @Test
  @DisplayName("TC-R22 结构化身份读取过滤仓储返回的停用及待接入权限事实")
  void R22_stalePermissionSystemsDoNotExport() {
    for (boolean pending : List.of(true, false)) {
      Fixture f = new Fixture();
      ApplicationSystemEntity unavailable = new ApplicationSystemEntity("stale", "陈旧系统");
      ReflectionTestUtils.setField(unavailable, "id", 2L);
      unavailable.setEnabled(pending);
      unavailable.setConnectionStatus(
          pending
              ? com.municipal.rbaccore.service.port.resource.ConnectionStatus.PENDING
              : com.municipal.rbaccore.service.port.resource.ConnectionStatus.CONNECTED);
      PermissionEntity stale =
          new PermissionEntity(unavailable, "stale", "陈旧权限", PermissionType.BUTTON);
      ReflectionTestUtils.setField(stale, "id", 2L);
      when(f.permissionRows.directPermissions(1L, Set.of(1L), Set.of(SYSTEM)))
          .thenReturn(List.of(f.entityPermission, stale));
      assertEquals(List.of("directory"), f.structured.current(HEADER).permissions());
    }
  }
}
