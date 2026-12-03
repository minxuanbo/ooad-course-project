package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.onboarding.SafeOpenApiReader;
import com.municipal.rbaccore.service.port.error.BusinessException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证应用OpenAPI导入解析接受的结构和失败边界。 */
class R18OpenApiImportBoundaryTest {
  /** 导入仅认内联OpenAPI3操作；重复、外链和畸形规范明确拒绝。 */
  @Test
  @DisplayName("TC-R18 JSON和YAML导入正常及畸形规范直接用例")
  void R18_OpenApiGrammar() {
    SafeOpenApiReader reader = new SafeOpenApiReader();
    assertEquals(
        "read",
        reader
            .read(
                "openapi: 3.1.0\n"
                    + "paths:\n"
                    + "  /items:\n"
                    + "    summary: ignored\n"
                    + "    get:\n"
                    + "      operationId: read")
            .getFirst()
            .operationId());
    List<String> invalid =
        List.of(
            "null",
            "[]",
            "{openapi: 3}",
            "{openapi: 2.0.0, paths: {}}",
            "{openapi: 3.0.0}",
            "{openapi: 3.0.0, paths: []}",
            "{openapi: 3.0.0, paths: {bad: {get: {operationId: read}}}}",
            "{openapi: 3.0.0, paths: {/a: 1}}",
            "{openapi: 3.0.0, paths: {/a: {$ref: other.yaml}}}",
            "{openapi: 3.0.0, paths: {/a: {get: 1}}}",
            "{openapi: 3.0.0, paths: {/a: {get: {}}}}",
            "{openapi: 3.0.0, paths: {/a: {get: {operationId: 1}}}}",
            "{openapi: 3.0.0, paths: {/a: {get: {operationId: bad!}}}}",
            "{openapi: 3.0.0, paths: {/a: {get: {operationId: read}, post: {operationId: read}}}}",
            "{openapi: 3.0.0, paths: {}}",
            "{openapi: 3.0.0, paths: {'/a?b': {get: {operationId: read}}}}",
            "{openapi: 3.0.0, paths: {12: {get: {operationId: read}}}}",
            "!!java.lang.String {}",
            "{openapi: 3.0.0, openapi: 3.1.0, paths: {}}");
    for (String document : invalid)
      assertEquals(
          "OPENAPI_INVALID",
          assertThrows(BusinessException.class, () -> reader.read(document), document).getCode());
    String longPath = "/" + "a".repeat(512);
    assertThrows(
        BusinessException.class,
        () ->
            reader.read(
                "{openapi: 3.0.0, paths: {'" + longPath + "': {get: {operationId: read}}}}"));
    StringBuilder many = new StringBuilder("openapi: 3.0.0\npaths:\n");
    for (int i = 0; i < 1000; i++)
      many.append("  /a")
          .append(i)
          .append(":\n    get:\n      operationId: a")
          .append(i)
          .append('\n');
    assertEquals(1000, reader.read(many.toString()).size());
    many.append("  /overflow:\n    get:\n      operationId: overflow\n");
    assertEquals(
        "OPENAPI_INVALID",
        assertThrows(BusinessException.class, () -> reader.read(many.toString())).getCode());
  }
}
