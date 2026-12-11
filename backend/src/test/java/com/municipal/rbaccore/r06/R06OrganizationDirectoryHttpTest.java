package com.municipal.rbaccore.r06;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.ddd.JpaAuthorizationRepositoryAdapter;
import com.municipal.rbaccore.infrastructure.persistence.ddd.JpaUserRepositoryAdapter;
import com.municipal.rbaccore.service.ddd.domain.model.AuthorizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.OrganizationFacts;
import com.municipal.rbaccore.service.ddd.domain.model.Role;
import com.municipal.rbaccore.service.ddd.domain.model.SearchCriteria;
import com.municipal.rbaccore.service.port.user.UserQuery;
import com.municipal.rbaccore.shared.OrganizationManagementHttpFixture;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 核对组织和人员目录的查询范围及筛选。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-user-test")
@ActiveProfiles("core-user-test")
class R06OrganizationDirectoryHttpTest extends OrganizationManagementHttpFixture {
  /** 数据库先过滤状态和范围，空范围及极大页码不能退回全量数据。 */
  @Test
  @DisplayName("TC-R06 真实JPA查询处理空范围、停用筛选、越末页及墓碑")
  void R06_ReadAdaptersKeepEmptyScopesAndTypedFilters() {
    String admin = token(1);
    jdbc.update("UPDATE users SET enabled=0 WHERE id=4");
    fixtureData().person(4);
    JsonNode filtered =
        call(HttpMethod.GET, USERS + "?enabled=false", admin, null).getBody().path("data");
    assertEquals(1, filtered.path("total").asInt());
    assertEquals(4, filtered.path("items").get(0).path("id").asInt());
    UserQuery query = new UserQuery();
    query.setSize(20);
    query.setEnabled(false);
    query.setDepartmentId(2L);
    assertEquals(1, userQueries.list("Bearer " + admin, query).getTotal());
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              JpaUserRepositoryAdapter adapter =
                  new JpaUserRepositoryAdapter(
                      userRows,
                      roleRows,
                      departmentRows,
                      org.mockito.Mockito.mock(
                          com.municipal.rbaccore.infrastructure.persistence.repository
                              .ImportSourceJpaRepository.class));
              OrganizationFacts.Scope empty = new OrganizationFacts.Scope(java.util.Set.of());
              assertEquals(
                  0,
                  adapter.search(new SearchCriteria.Users(empty, null, null, null, 0, 20)).total());
              assertEquals(0, adapter.statistics(empty).total());
              JpaAuthorizationRepositoryAdapter authorization =
                  new JpaAuthorizationRepositoryAdapter(userRows, roleRows, departmentRows);
              assertEquals(
                  List.of("custom"),
                  authorization
                      .candidates(
                          new AuthorizationFacts.AssignableRoleCriteria(
                              5, true, java.util.Set.of(), null, 0, 20))
                      .items()
                      .stream()
                      .map(Role::code)
                      .toList());
              assertNull(directory.department(1L).orElseThrow().parentId());
              assertEquals(1L, directory.department(2L).orElseThrow().parentId());
              assertTrue(directory.users(1L, null, 2, 20).items().isEmpty());
              assertTrue(directory.users(1L, null, Integer.MAX_VALUE, 100).items().isEmpty());
              assertTrue(
                  directory
                      .departments(1L, 1L, null, 2, 20)
                      .items()
                      .isEmpty());
              assertTrue(
                  directory
                      .departments(1L, 1L, null, Integer.MAX_VALUE, 100)
                      .items()
                      .isEmpty());
              jdbc.update("UPDATE departments SET deleted=1 WHERE id=3");
              assertTrue(directory.department(3L).isEmpty());
              status.setRollbackOnly();
            });
  }

  /** 按当前父子关系分别读祖先和后代，遇到墓碑中断遍历。 */
  @Test
  @DisplayName("TC-R06 部门递归查询包含自身和有效路径，墓碑阻断遍历")
  void R06_RecursiveDepartmentQueriesStopAtTombstones() {
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              jdbc.update(
                  "INSERT INTO departments(id,code,name,parent_id)"
                      + " VALUES(4,'peer-dept','兄弟部门',1)");
              assertEquals(Set.of(1L, 2L, 3L), departmentRows.ancestorIds(3L));
              assertEquals(List.of(2L, 3L), departmentRows.subtreeIds(2L).stream().sorted().toList());
              assertEquals(List.of(3L), departmentRows.subtreeIds(3L));
              assertTrue(departmentRows.ancestorIds(99999L).isEmpty());
              assertTrue(departmentRows.subtreeIds(99999L).isEmpty());

              jdbc.update("UPDATE departments SET deleted=1 WHERE id=2");
              assertEquals(Set.of(3L), departmentRows.ancestorIds(3L));
              assertEquals(List.of(1L, 4L), departmentRows.subtreeIds(1L).stream().sorted().toList());
              assertTrue(departmentRows.ancestorIds(2L).isEmpty());
              assertTrue(departmentRows.subtreeIds(2L).isEmpty());
              status.setRollbackOnly();
            });
  }

  /** 已删除部门不能作为人员目录的过滤根，与未知部门返回相同错误。 */
  @Test
  @DisplayName("TC-R06 人员筛选拒绝已删除部门并保留未知目标错误")
  void R06_UserSearchRejectsDepartmentTombstone() {
    String admin = token(1);
    assertEquals(
        200, call(HttpMethod.DELETE, DEPARTMENTS + "/3", admin, null).getStatusCode().value());
    ResponseEntity<JsonNode> deleted = call(HttpMethod.GET, USERS + "?departmentId=3", admin, null);
    assertEquals(404, deleted.getStatusCode().value());
    assertEquals("RESOURCE_NOT_FOUND", deleted.getBody().path("code").asText());
    ResponseEntity<JsonNode> unknown =
        call(HttpMethod.GET, USERS + "?departmentId=99999", admin, null);
    assertEquals(404, unknown.getStatusCode().value());
    assertEquals("RESOURCE_NOT_FOUND", unknown.getBody().path("code").asText());
  }

  /** 人员目录返回职位和保存的角色状态，停用角色仍可识别。 */
  @Test
  @DisplayName("TC-R06 人员目录保留职位及停用角色关系")
  void R06_DirectoryShowsStoredPersonSummary() {
    String admin = token(1);
    jdbc.update("UPDATE roles SET enabled=0 WHERE id=3");
    JsonNode list =
        call(HttpMethod.GET, USERS + "?page=0&size=20", admin, null).getBody().path("data");
    JsonNode employee = list.path("items").get(3);
    assertEquals("只读职位", employee.path("position").asText());
    assertTrue(employee.path("enabled").asBoolean());
    assertFalse(employee.path("roles").get(0).path("enabled").asBoolean());
  }
}
