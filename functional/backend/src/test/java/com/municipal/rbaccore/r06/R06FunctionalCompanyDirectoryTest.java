package com.municipal.rbaccore.r06;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.shared.FunctionalManagementFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** 验证函数式工程的人员目录按全公司分页且指定不存在的部门不返回全量。 */
class R06FunctionalCompanyDirectoryTest extends FunctionalManagementFixture {
  /** 人员目录按全公司分页且指定不存在的部门不返回全量。 */
  @Test
  @DisplayName("TC-R06 人员目录按全公司分页且指定不存在的部门不返回全量")
  void R06_companyDirectory() throws Exception {
    String bearer = token("admin", ADMIN_PASSWORD);
    ResponseEntity<String> page = request("GET", USERS + "?size=1&page=0", bearer, null);
    assertEquals(200, page.getStatusCode().value());
    assertEquals(1, body(page).at("/data/items").size());
    assertEquals(jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class).longValue(),
        body(page).at("/data/total").asLong());
    assertEquals(404, request("GET", USERS + "?departmentId=9007199254740991", bearer, null)
        .getStatusCode().value());
  }
}
