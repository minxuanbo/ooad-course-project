package com.municipal.rbaccore.r36;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.web.RoleParameterBinding;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.WebDataBinder;

/** 核对角色接口原始十进制参数绑定。 */
class R36DecimalBindingContractTest {
  /** null和带符号的字符串不得通过十进制转换器，而合法输入仍按Long解析。 */
  @Test
  @DisplayName("TC-R36 十进制参数绑定拒绝null和符号且不截断大整数")
  void R36_DecimalBindingRejectsMissingRawText() {
    WebDataBinder binder = new WebDataBinder(null);
    new RoleParameterBinding().bindDecimalParameters(binder);
    java.beans.PropertyEditor editor = binder.findCustomEditor(Long.class, null);
    assertThrows(IllegalArgumentException.class, () -> editor.setAsText(null));
    assertThrows(IllegalArgumentException.class, () -> editor.setAsText("+1"));
    editor.setAsText("9007199254740991");
    assertEquals(9007199254740991L, editor.getValue());
  }
}
