package com.municipal.rbaccore.r35;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.municipal.rbaccore.bootstrap.ImportCommand;
import com.municipal.rbaccore.service.port.importing.BootstrapCredentials;
import com.municipal.rbaccore.service.port.importing.ImportReport;
import com.municipal.rbaccore.service.port.importing.ImportUseCase;
import com.municipal.rbaccore.shared.BootstrapLauncherFixture;
import java.nio.file.Path;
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

/** 核对两个后端共用的离线导入命令和敏感信息保护。 */
@ExtendWith(OutputCaptureExtension.class)
class R35ImportCommandContractTest {
  @TempDir
  Path temporary;

  /** 口令由环境传入用例，导入报告及命令消息不得包含明文。 */
  @Test
  @DisplayName("TC-R35 离线导入口令和目录正确传入，输出不泄露口令")
  void R35_ImportReadsCredentialsAndClosesContext(CapturedOutput output) {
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
}
