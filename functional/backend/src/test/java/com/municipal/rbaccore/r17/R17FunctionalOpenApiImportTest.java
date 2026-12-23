package com.municipal.rbaccore.r17;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.configuration.SafeOpenApiReader;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.configuration.ApplicationConfigurationPlan.Api;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对导入接口的方法与路径。 */
class R17FunctionalOpenApiImportTest {
  /** 同一路径可登记不同方法，重复路由拒绝导入。 */
  @Test
  @DisplayName("TC-R17 同一路径可登记不同方法，重复路由拒绝导入")
  void R17_openApiImport() {
    String spec = """
        openapi: 3.0.3
        paths:
          /records:
            get: {}
            post: {operationId: createRecord}
        """;
    SafeOpenApiReader reader = new SafeOpenApiReader();
    assertEquals(List.of("GET", "POST"), reader.read(spec).stream().map(Api::method).toList());
    BusinessException conflict = assertThrows(BusinessException.class,
        () -> reader.read(spec.replace("post:", "GET:")));
    assertEquals("OPENAPI_INVALID", conflict.getCode());
  }
}
