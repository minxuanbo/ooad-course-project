package com.municipal.rbaccore.r21;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** 验证函数式工程的精确匹配接入路径且跨域策略不误放相似地址。 */
class R21FunctionalCorsRoutingTest {
  /** 精确匹配接入路径且跨域策略不误放相似地址。 */
  @Test
  @DisplayName("TC-R21 精确匹配接入路径且跨域策略不误放相似地址")
  void R21_corsRouting() throws Exception {
    ApplicationProfileJpaRepository profiles = mock(ApplicationProfileJpaRepository.class);
    String allowed = "https://client.example";
    for (boolean split : new boolean[] {true, false}) {
      IdentityWebConfiguration config = new IdentityWebConfiguration(
          profiles, new String[] {"", allowed}, "fullpower", split);
      for (String path : new String[] {"/auth/me", "/auth/me/extra"}) {
        for (String method : new String[] {"GET", "POST"}) {
          MockHttpServletRequest request = new MockHttpServletRequest(method, "/rbac" + path);
          request.setContextPath("/rbac");
          request.addHeader("Origin", allowed);
          MockHttpServletResponse response = new MockHttpServletResponse();
          config.identityCors().getFilter().doFilter(request, response, new MockFilterChain());
          boolean delegated = split && method.equals("GET") && path.equals("/auth/me");
          assertEquals(delegated ? null : allowed, response.getHeader("Access-Control-Allow-Origin"));
        }
      }
    }
    verifyNoInteractions(profiles);
  }
}
