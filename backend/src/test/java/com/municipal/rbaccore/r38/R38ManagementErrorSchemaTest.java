package com.municipal.rbaccore.r38;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对固定接口契约和共享错误协议。 */
class R38ManagementErrorSchemaTest {
  /** 路由404/405和部门规则错误保持独立语义，不能为了迎合旧枚举而归并为参数错误。 */
  @Test
  @DisplayName("TC-R38 OpenAPI声明路由及部门管理的全部专用错误码")
  void R38_errorSchemaContainsRoutingAndDepartmentCodes() throws Exception {
    JsonNode schema =
        new ObjectMapper()
            .readTree(Files.readString(TestProjectPaths.repository().resolve("api/openapi.json")))
            .at("/components/schemas/Error/properties/code/enum");
    List<String> codes =
        StreamSupport.stream(schema.spliterator(), false).map(JsonNode::asText).toList();
    for (String code :
        List.of(
            "ENDPOINT_NOT_FOUND",
            "METHOD_NOT_ALLOWED",
            "DEPARTMENT_TYPE_INVALID",
            "DEPARTMENT_ROOT_REQUIRED",
            "DEPARTMENT_NOT_EMPTY",
            "CONSTRAINT_SCOPE_IN_USE",
            "DEPARTMENT_NAME_CONFLICT")) {
      assertTrue(codes.contains(code), "OpenAPI未声明实际HTTP错误码：" + code);
    }
  }
}
