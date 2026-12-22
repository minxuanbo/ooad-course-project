package com.municipal.rbaccore.r18;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.onboarding.SafeOpenApiReader;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan.Operation;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证函数式工程的同一路径可登记不同方法但操作编号必须唯一。 */
class R18FunctionalOpenApiImportTest {
  /** 同一路径可登记不同方法但操作编号必须唯一。 */
  @Test
  @DisplayName("TC-R18 同一路径可登记不同方法但操作编号必须唯一")
  void R18_openApiImport() {
    String spec = """
        openapi: 3.0.3
        paths:
          /records:
            get: {operationId: readRecords}
            post: {operationId: createRecord}
        """;
    SafeOpenApiReader reader = new SafeOpenApiReader();
    assertEquals(List.of("POST", "GET"), reader.read(spec).stream().map(Operation::method).toList());
    BusinessException conflict = assertThrows(BusinessException.class,
        () -> reader.read(spec.replace("createRecord", "readRecords")));
    assertEquals("OPENAPI_INVALID", conflict.getCode());
  }
}
