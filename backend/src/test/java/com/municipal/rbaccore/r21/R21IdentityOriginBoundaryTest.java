package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;

import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 验证外部身份的精确浏览器来源和值归一化。 */
class R21IdentityOriginBoundaryTest {
  /** 入口仅提取精确Origin，默认端口归一化且不接受凭据或相对路径。 */
  @Test
  @DisplayName("TC-R21 Origin边界不开放任意来源")
  void R21_OriginBoundaries() {
    assertEquals(
        "http://example.com",
        IdentityWebConfiguration.origin("http://EXAMPLE.COM:80/a").orElseThrow());
    assertEquals(
        "https://example.com",
        IdentityWebConfiguration.origin("HTTPS://EXAMPLE.COM:443/a").orElseThrow());
    assertEquals(
        "https://example.com:8443",
        IdentityWebConfiguration.origin("https://example.com:8443/a").orElseThrow());
    assertEquals(
        "http://example.com:8080",
        IdentityWebConfiguration.origin("http://example.com:8080/a").orElseThrow());
    for (String invalid :
        List.of(
            "/relative",
            "http:/missing-host",
            "",
            "ftp://example.com",
            "https://user:secret@example.com",
            "https://example.com/#fragment",
            "not a url")) assertTrue(IdentityWebConfiguration.origin(invalid).isEmpty(), invalid);
  }
}
