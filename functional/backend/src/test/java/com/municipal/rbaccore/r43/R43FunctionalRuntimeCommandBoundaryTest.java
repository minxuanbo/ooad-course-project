package com.municipal.rbaccore.r43;

import com.municipal.rbaccore.bootstrap.ImportCommand;
import com.municipal.rbaccore.bootstrap.FunctionalApplication;
import com.municipal.rbaccore.shared.BootstrapLauncherFixture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.service.port.importing.BootstrapCredentials;
import com.municipal.rbaccore.service.port.importing.ImportReport;
import com.municipal.rbaccore.service.port.importing.ImportUseCase;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;

/** 核对离线导入和产品入口的不同启动环境。 */
@ExtendWith(OutputCaptureExtension.class)
class R43FunctionalRuntimeCommandBoundaryTest {
  @TempDir
  Path temporary;

  /** 口令由环境传入用例，导入报告及命令消息不得包含明文。 */
  @Test
  @DisplayName("TC-R43 离线导入口令和目录正确传入，输出不泄露口令")
  void R43_ImportReadsCredentialsAndClosesContext(CapturedOutput output) {
    ImportUseCase service = mock(ImportUseCase.class);
    when(service.importDirectory(any(), any())).thenReturn(new ImportReport(1, 1, 1, 2, 0, 2L, "org", "users"));
    MockEnvironment environment = new MockEnvironment()
        .withProperty("rbac.core.import.employee-password", "employee-test-secret")
        .withProperty("rbac.core.import.admin-password", "admin-test-secret")
        .withProperty("rbac.core.import.source-dir", temporary.toString());
    GenericApplicationContext context = new GenericApplicationContext();
    context.setEnvironment(environment);
    context.registerBean(ImportUseCase.class, () -> service);
    context.refresh();
    try (MockedConstruction<SpringApplication> applications = BootstrapLauncherFixture.launcher(context)) {
      ImportCommand.main(new String[0]);
      ArgumentCaptor<BootstrapCredentials> credentials = ArgumentCaptor.forClass(BootstrapCredentials.class);
      verify(service).importDirectory(eq(temporary), credentials.capture());
      assertEquals("admin", credentials.getValue().getAdminUsername());
      assertEquals("employee-test-secret", credentials.getValue().getEmployeePassword());
      assertEquals("admin-test-secret", credentials.getValue().getAdminPassword());
      assertFalse(output.getOut().contains("test-secret"));
      assertTrue(output.getOut().contains("organizationSha256=org"));
      verify(applications.constructed().getFirst()).setWebApplicationType(WebApplicationType.NONE);
    }
    assertFalse(context.isActive());
  }

  /** 产品入口保持Servlet类型和独立配置，不意外变成离线导入。 */
  @Test
  @DisplayName("TC-R43 产品main以Servlet和运行配置启动")
  void R43_ProductMainUsesRuntimeConfiguration() {
    GenericApplicationContext context = new GenericApplicationContext();
    context.refresh();
    try (context; MockedConstruction<SpringApplication> applications = BootstrapLauncherFixture.launcher(context)) {
      FunctionalApplication.main(new String[] {"--server.port=0"});
      SpringApplication application = applications.constructed().getFirst();
      verify(application).setWebApplicationType(WebApplicationType.SERVLET);
      verify(application).setDefaultProperties(Map.of("spring.config.name", "application-core-runtime"));
      verify(application).run(new String[] {"--server.port=0"});
    }
  }
}
