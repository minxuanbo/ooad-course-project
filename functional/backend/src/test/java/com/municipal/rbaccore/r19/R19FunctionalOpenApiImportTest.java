package com.municipal.rbaccore.r19;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.onboarding.SafeOpenApiReader;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.onboarding.OnboardingPlan.Operation;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对导入接口的方法与操作编号。 */
class R19FunctionalOpenApiImportTest {
  /** 同一路径可登记不同方法但操作编号必须唯一。 */
  @Test
  @DisplayName("TC-R19 同一路径可登记不同方法但操作编号必须唯一")
  void R19_openApiImport() {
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
