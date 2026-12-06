package com.municipal.rbaccore.r05;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

/** 核对有效授权链及当前账号状态对受控操作的影响。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R05PermissionProjectionHttpTest extends OrganizationManagementHttpFixture {
  /** 本人权限投影保留真实父ID，不凭导航祖先补发授权。 */
  @Test
  @DisplayName("TC-R05 本人已授权子权限保留父ID但不额外授予祖先")
  void R05_SelectedChildRetainsItsParentId() {
    Long child =
        jdbc.queryForObject(
            "SELECT MIN(id) FROM permissions WHERE system_id=1 AND id<>1", Long.class);
    jdbc.update(
        "INSERT INTO permissions(id,system_id,code,name,type,enabled)"
            + " VALUES(997,1,'unassigned.parent','未授父菜单','MENU',1)");
    jdbc.update("UPDATE permissions SET parent_id=997 WHERE id=?", child);
    try {
      JsonNode data =
          call(HttpMethod.GET, MY_PERMISSIONS, token(1), null)
              .getBody()
              .path("data")
              .path("permissions");
      JsonNode selected =
          java.util.stream.StreamSupport.stream(data.spliterator(), false)
              .filter(item -> item.path("id").asLong() == child)
              .findFirst()
              .orElseThrow();
      assertEquals(997, selected.path("parentId").asInt());
      assertFalse(
          java.util.stream.StreamSupport.stream(data.spliterator(), false)
              .anyMatch(item -> item.path("id").asLong() == 997));
    } finally {
      jdbc.update("UPDATE permissions SET parent_id=NULL WHERE id=?", child);
      jdbc.update("DELETE FROM permissions WHERE id=997");
    }
  }
}
