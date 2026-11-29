package com.municipal.rbaccore.r37;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.config.RuntimeConfiguration;
import com.municipal.rbaccore.infrastructure.persistence.entity.ApiResourceEntity;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import com.municipal.rbaccore.shared.ResourceContractFixture;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/** 验证资源保存发生数据库故障时整体回滚。 */
@SpringBootTest(
    classes = RuntimeConfiguration.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.config.name=application-core-resource-test")
@ActiveProfiles("core-resource-test")
@Import(ResourceContractFixture.LockFixtures.class)
class R37ResourceContractTest extends ResourceContractFixture {
  /** 强制中途约束故障，验证已删除的旧映射及已修改字段随同事务恢复。 */
  @Test
  @DisplayName("TC-R37 保存边界翻译数据库冲突并整体回滚")
  void R37_RollsBackDatabaseFailure() throws Exception {
    String token = token("t07-admin");
    long target = permissionIds.get("rbac.logs.read");
    List<Long> original = savedApiIds(target);
    long usersApi = apiIds.get(new RbacCatalog.Route("GET", USERS));
    jdbc.execute(
        "CREATE TRIGGER t07_fail_mapping BEFORE INSERT ON permission_apis FOR EACH ROW BEGIN IF"
            + " NEW.permission_id="
            + target
            + " AND NEW.api_id="
            + usersApi
            + " THEN SIGNAL SQLSTATE '23000' SET MYSQL_ERRNO=1062,MESSAGE_TEXT='T07 forced"
            + " failure'; END IF; END");
    try {
      assertError(
          request("PUT", mapping(target), token, Map.of("ids", List.of(usersApi))),
          409,
          "DATA_CONFLICT");
      assertEquals(original, savedApiIds(target));
    } finally {
      jdbc.execute("DROP TRIGGER t07_fail_mapping");
    }
    data(request("PUT", mapping(target), token, Map.of("ids", List.of(usersApi))));
    assertEquals(List.of(usersApi), savedApiIds(target));
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            new TransactionTemplate(transactions)
                .executeWithoutResult(
                    status ->
                        apis.saveAndFlush(
                            new ApiResourceEntity(
                                systems.findById(systemId).orElseThrow(), "GET", USERS))));
    assertEquals(34, apis.count());
  }
}
