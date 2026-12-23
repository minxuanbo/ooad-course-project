package com.municipal.rbaccore.r24;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.infrastructure.persistence.repository.ApplicationProfileJpaRepository;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** 核对外部身份接口的跨域处理。 */
class R24FunctionalCorsRoutingTest {
  private static final String IDENTITY = "/auth/me";
  private static final String OTHER_PATH = "/auth/me/extra";
  private static final String CONTEXT = "/rbac";

  /** 精确匹配接入路径且跨域策略不误放相似地址。 */
  @Test
  @DisplayName("TC-R24 精确匹配接入路径且跨域策略不误放相似地址")
  void R24_corsRouting() throws Exception {
    ApplicationProfileJpaRepository profiles = mock(ApplicationProfileJpaRepository.class);
    String allowed = "https://client.example";
    checkRoutes(profiles, allowed, "functional", true, false);
    checkRoutes(profiles, allowed, "fullpower", false, false);
    checkRoutes(profiles, allowed, "fullpower", true, true);
    verifyNoInteractions(profiles);
  }

  /** 只有满血模型启用响应式读取时，才将本人查询交给另一条过滤链。 */
  private void checkRoutes(
      ApplicationProfileJpaRepository profiles, String allowed, String strategy,
      boolean reactiveEnabled, boolean delegatedRead) throws Exception {
    IdentityWebConfiguration config = new IdentityWebConfiguration(
        profiles, new String[] {"", allowed}, strategy, reactiveEnabled);
    for (String path : new String[] {IDENTITY, OTHER_PATH}) {
      for (String method : new String[] {"GET", "POST"}) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, CONTEXT + path);
        request.setContextPath(CONTEXT);
        request.addHeader("Origin", allowed);
        MockHttpServletResponse response = new MockHttpServletResponse();
        config.identityCors().getFilter().doFilter(request, response, new MockFilterChain());
        boolean delegated = delegatedRead && method.equals("GET") && path.equals(IDENTITY);
        assertEquals(delegated ? null : allowed, response.getHeader("Access-Control-Allow-Origin"));
      }
    }
  }
}
