package com.municipal.rbaccore.r44;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.service.port.error.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 核对共享业务异常的参数错误契约。 */
class R44SharedErrorContractTest {
  /** 通用参数错误保持 HTTP 状态、稳定码和可展示消息。 */
  @Test
  @DisplayName("TC-R44 共享业务异常提供统一的参数错误")
  void R44_InvalidArgumentHasSharedErrorContract() {
    BusinessException compatibility = BusinessException.bad("公开输入说明");
    assertEquals(400, compatibility.getStatus());
    assertEquals("INVALID_ARGUMENT", compatibility.getCode());
    assertEquals("公开输入说明", compatibility.getMessage());
  }
}
